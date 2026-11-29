package br.com.obracontrol

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LaborActivitiesTest {
    private val day = LocalDate.of(2026, 11, 28)
    private val tasks = listOf("Preparação", "Montagem", "Acabamento").map { LaborActivity(name = it, progress = 40) }
    private val stage = Stage(name = "Bancada", budget = 100_001, progress = 40, plannedStart = day, plannedEnd = day.plusDays(10))
    private val payment = Payment(targetId = stage.id, amount = 20_000, date = day)
    private val project = Project(stages = listOf(stage), payments = listOf(payment),
        scheduledPayments = buildPaymentSchedule(CostKind.LABOR, stage.id, 100_001, 2, day.plusDays(7), true))

    @Test fun equalBlankValuesConserveEveryCentAndStayAutomaticAfterBackup() {
        val added = project.recordLaborActivities(stage.id, tasks)
        val rows = added.stages.single().laborAllocation().rows
        assertEquals(listOf(33_334L, 33_334L, 33_333L), rows.map { it.amount })
        assertEquals(100_001L, rows.sumOf { it.amount!! })
        assertTrue(rows.all { it.automatic && it.activity.cost == null })
        assertEquals(40, added.stages.single().laborProgress)
        val json = JSONObject(ProjectCodec.encode(added))
        assertEquals(16, json.getInt("version"))
        assertTrue(json.getJSONArray("stages").getJSONObject(0).getJSONArray("activities").getJSONObject(0).isNull("costCents"))
        assertEquals(added, ProjectCodec.decode(json.toString()))
    }

    @Test fun specifiedValuesAreReservedAndEveryAddRemoveAndBudgetChangeRecalculatesOnlyTheBlankShares() {
        val initial = stage.copy(budget = 120_000, activities = tasks.mapIndexed { i, task -> if (i == 0) task.copy(cost = 20_000) else task })
        assertEquals(listOf(20_000L, 50_000L, 50_000L), initial.laborAllocation().rows.map { it.amount })
        val fourth = LaborActivity(name = "Conferência", progress = 40)
        val added = project.copy(stages = listOf(initial)).recordLaborActivity(stage.id, fourth)
        assertEquals(listOf(20_000L, 33_334L, 33_333L, 33_333L), added.stages.single().laborAllocation().rows.map { it.amount })
        val changed = added.stages.single().copy(budget = 180_000)
        assertEquals(listOf(20_000L, 53_334L, 53_333L, 53_333L), changed.laborAllocation().rows.map { it.amount })
        assertEquals(tasks.map { it.id } + fourth.id, changed.activities.map { it.id })
        val removed = added.removeLaborActivity(stage.id, fourth.id)
        assertEquals(initial.laborAllocation(), removed.stages.single().laborAllocation())
        assertEquals(project.payments, removed.payments)
        assertEquals(project.scheduledPayments, removed.scheduledPayments)
    }

    @Test fun zeroUnknownAndExceededBudgetsNeverInventMoneyOrCreateNegativeShares() {
        val unknown = stage.copy(budget = null, activities = tasks)
        assertTrue(unknown.laborAllocation().rows.all { it.amount == null && !it.automatic })
        assertTrue(unknown.laborAllocation().partial)
        assertEquals(listOf(0L, 0L, 0L), unknown.copy(budget = 0).laborAllocation().rows.map { it.amount })
        val exceeded = stage.copy(budget = 100, activities = listOf(tasks[0].copy(cost = 150), tasks[1]))
        assertEquals(50L, exceeded.laborAllocation().excess)
        assertEquals(listOf(150L, 0L), exceeded.laborAllocation().rows.map { it.amount })
        val allPriced = stage.copy(budget = 1000, activities = listOf(tasks[0].copy(cost = 200)))
        assertEquals(800L, allPriced.laborAllocation().undistributed)
    }

    @Test fun activityBreakdownNeverAddsTheStageValueOrPaymentsAgainToTheFinancialTotals() {
        val added = project.recordLaborActivities(stage.id, tasks)
        assertEquals(Balance(project).total, Balance(added).total)
        assertEquals(Balance(project).paid, Balance(added).paid)
        assertEquals(Balance(project).laborToPay, Balance(added).laborToPay)
        assertEquals(project.payments, added.payments)
        assertEquals(project.scheduledPayments, added.scheduledPayments)
        // Explicit parcel dates and posted payments stay fixed; target metadata can expose the new forecast.
        assertEquals(CostPaymentCalendar(project).entries.map { listOf(it.key, it.date, it.amount, it.paid, it.label) },
            CostPaymentCalendar(added).entries.map { listOf(it.key, it.date, it.amount, it.paid, it.label) })
        assertEquals(project.payments, added.payments)
        assertEquals(project.scheduledPayments, added.scheduledPayments)
        assertEquals(added, added.recordLaborActivities(stage.id, tasks))
    }

    @Test fun progressUsesAllocatedValuesAndReopeningAChildReopensTheStageWithoutUndoingPayments() {
        val weighted = stage.copy(budget = 100_001, activities = listOf(tasks[0].copy(cost = 20_000, progress = 100), tasks[1].copy(progress = 0)))
        assertEquals(20, weighted.laborProgress)
        assertEquals(20, project.stageProgress(weighted).execution)
        val complete = weighted.copy(progress = 100, actualEnd = day, activities = weighted.activities.map { it.copy(progress = 100, actualEnd = day) })
        assertEquals(100, complete.laborProgress)
        val reopened = project.copy(stages = listOf(complete)).recordLaborActivity(stage.id, complete.activities[1].copy(progress = 0, actualEnd = null))
        assertEquals(20, reopened.stages.single().laborProgress)
        assertNull(reopened.stages.single().actualEnd)
        assertEquals(project.payments, reopened.payments)
        val freeIncomplete = weighted.copy(activities = listOf(tasks[0].copy(cost = 100_000, progress = 100), tasks[1].copy(cost = 0, progress = 0)))
        assertEquals(99, freeIncomplete.laborProgress)
        assertEquals(50, weighted.copy(budget = null).laborProgress)
    }

    @Test fun taskDatesEnterTheSameGanttAndAgendaWhileFinancialDatesRemainUnchanged() {
        val added = project.recordLaborActivities(stage.id, tasks.mapIndexed { i, task -> if (i == 0) task.copy(plannedEnd = day.plusDays(40)) else task })
        val agenda = WorkAgenda(added, Balance(added), day).entries.filter { it.kind == AgendaKind.ACTIVITY }
        assertEquals(3, agenda.size)
        assertEquals(3, agenda.map { it.key }.distinct().size)
        assertEquals(day.plusDays(40), agenda.single { it.activityId == tasks.first().id }.date)
        val rows = added.ganttRows(day, LaborSpendCalendar(added, Balance(added)))
        assertTrue(GanttAxis.from(rows)!!.end >= day.plusDays(40))
        assertEquals(project.payments, added.payments)
        assertEquals(project.scheduledPayments, added.scheduledPayments)
        // Explicit parcel dates and posted payments stay fixed; target metadata can expose the new forecast.
        assertEquals(CostPaymentCalendar(project).entries.map { listOf(it.key, it.date, it.amount, it.paid, it.label) },
            CostPaymentCalendar(added).entries.map { listOf(it.key, it.date, it.amount, it.paid, it.label) })
        val partialDates = added.stages.single().copy(plannedEnd = null, activities = tasks)
        val partialProject = project.copy(stages = listOf(partialDates))
        assertNotNull(GanttAxis.from(partialProject.ganttRows(day, LaborSpendCalendar(partialProject, Balance(partialProject)))))
    }

    @Test fun versionTwelveLoadsWithoutTasksAndMergingNewTasksPreservesLocalEditsAndIds() {
        val legacy = JSONObject(ProjectCodec.encode(project)).put("version", 12)
        legacy.getJSONArray("stages").getJSONObject(0).remove("activities")
        assertEquals(project, ProjectCodec.decode(legacy.toString()))
        val local = project.recordLaborActivity(stage.id, tasks[0].copy(cost = 30_000, notes = "Edição local"))
        val incoming = project.recordLaborActivities(stage.id, listOf(tasks[0].copy(cost = 60_000), tasks[1]))
        val merged = local.mergeFrom(incoming).project
        assertEquals(2, merged.stages.single().activities.size)
        assertEquals(30_000L, merged.stages.single().activities.first().cost)
        assertEquals("Edição local", merged.stages.single().activities.first().notes)
        assertEquals(project.payments, merged.payments)
        assertEquals(merged, merged.mergeFrom(incoming).project)
        assertEquals(merged, ProjectCodec.decode(ProjectCodec.encode(merged)))
    }

    @Test fun malformedActivitiesAndMissingStagesAreRejectedBeforeSaving() {
        assertThrows(IllegalArgumentException::class.java) { project.recordLaborActivity("missing", tasks[0]) }
        listOf(tasks[0].copy(name = ""), tasks[0].copy(cost = -1), tasks[0].copy(progress = 101),
            tasks[0].copy(plannedStart = day.plusDays(2), plannedEnd = day), tasks[0].copy(actualEnd = day, progress = 40))
            .forEach { task -> assertThrows(IllegalArgumentException::class.java) { project.recordLaborActivity(stage.id, task) } }
        assertEquals(0, project.stages.single().activities.size)
    }
}
