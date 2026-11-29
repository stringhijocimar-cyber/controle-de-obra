package br.com.obracontrol

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class StageDependenciesTest {
    private val day = LocalDate.of(2026, 11, 29)
    private fun stage(id: String, start: Long? = 0, end: Long? = 2, previous: List<String> = emptyList()) = Stage(id = id, name = id,
        plannedStart = start?.let(day::plusDays), plannedEnd = end?.let(day::plusDays), predecessorStageIds = previous)
    private fun task(id: String, start: Long?, end: Long?) = LaborActivity(id = id, name = id,
        plannedStart = start?.let(day::plusDays), plannedEnd = end?.let(day::plusDays))

    @Test fun stageLinksShiftItsActivitiesTogetherAndPreserveBaselineAndBudget() {
        val a = stage("a")
        val b = stage("b", 0, 5, listOf("a")).copy(budget = 100_001, activities = listOf(task("early", 0, 1), task("late", 3, 4)))
        val p = Project(stages = listOf(b, a)); p.validate(); val schedule = ActivitySchedule(p)
        assertEquals(GanttPeriod(day.plusDays(3), day.plusDays(4)), schedule.period("b", "early"))
        assertEquals(GanttPeriod(day.plusDays(6), day.plusDays(7)), schedule.period("b", "late"))
        assertEquals(GanttPeriod(day.plusDays(3), day.plusDays(7)), schedule.stagePeriods["b"])
        assertEquals(listOf("a", "b"), schedule.orderedStages().map { it.id })
        assertEquals(day, p.stages.first().plannedStart); assertEquals(100_001L, Balance(p).laborForecast)
        assertEquals(listOf(50_001L, 50_000L), b.laborAllocation().rows.map { it.amount })
    }

    @Test fun actualStageFinishTakesPriorityAndMultipleStagesAndMaterialGatesCombine() {
        val a = stage("a", 0, 12).copy(progress = 100, actualEnd = day.plusDays(1))
        val c = stage("c", 0, 3)
        val b = stage("b", 0, 2, listOf("a", "c")).copy(requiredPurchaseIds = listOf("p"), dueDate = day.plusDays(20))
        val p = Project(stages = listOf(a, c, b), purchases = listOf(Purchase(id = "p", name = "Material", total = 30_000, deliveryExpected = day.plusDays(7))))
        p.validate(); assertEquals(day.plusDays(7), ActivitySchedule(p).stagePeriods["b"]?.start)
        val received = p.applyPurchaseDelivery(PurchaseDeliveryChange("p", day.plusDays(7), day.plusDays(2), 100))
        assertEquals(day.plusDays(4), ActivitySchedule(received).stagePeriods["b"]?.start)
        assertEquals(p.stages, received.stages)
        assertEquals(day.plusDays(20), received.costTarget(CostKind.LABOR, "b")?.due)
    }

    @Test fun taskFinishDrivesStageSuccessorAndUnspecifiedPaymentEstimate() {
        val a = stage("a", 0, 1).copy(activities = listOf(task("later", 5, 7)))
        val b = stage("b", 0, 2, listOf("a")).copy(budget = 100_000)
        val p = Project(stages = listOf(a, b)); p.validate()
        assertEquals(day.plusDays(7), p.costTarget(CostKind.LABOR, "a")?.due)
        assertEquals(day.plusDays(7), WorkAgenda(p, Balance(p), day).entries.first { it.targetId == "a" && it.kind == AgendaKind.STAGE }.date)
        assertEquals(day.plusDays(8), ActivitySchedule(p).stagePeriods["b"]?.start)
        assertEquals(day.plusDays(10), p.costTarget(CostKind.LABOR, "b")?.due)
        assertEquals(day.plusDays(10), WorkAgenda(p, Balance(p), day).entries.first { it.targetId == "b" && it.kind == AgendaKind.STAGE }.date)
        assertEquals(setOf("b"), ActivitySchedule(p).stageSuccessorsOf("a"))
    }

    @Test fun missingDatesBlockTheSuccessorButActualFinishCanReleaseIt() {
        val a = stage("a", null, null); val b = stage("b", previous = listOf("a"))
        val p = Project(stages = listOf(a, b))
        assertNull(ActivitySchedule(p).stagePeriods["b"])
        val actual = p.copy(stages = listOf(a.copy(progress = 100, actualEnd = day), b))
        assertEquals(day.plusDays(1), ActivitySchedule(actual).stagePeriods["b"]?.start)
    }

    @Test fun invalidAndMixedCyclesAreRejectedAndPickerFindsIndirectSuccessors() {
        val a = stage("a"); val b = stage("b", previous = listOf("a"))
        listOf(listOf(a.copy(predecessorStageIds = listOf("a"))), listOf(a.copy(predecessorStageIds = listOf("x"))),
            listOf(a, b.copy(predecessorStageIds = listOf("a", "a"))), listOf(a.copy(predecessorStageIds = listOf("b")), b)).forEach {
            assertThrows(IllegalArgumentException::class.java) { Project(stages = it).validate() }
        }
        val ta = task("ta", 0, 1).copy(predecessors = listOf(ActivityRef("b", "tb")))
        assertThrows(IllegalArgumentException::class.java) { Project(stages = listOf(a.copy(activities = listOf(ta)), b.copy(activities = listOf(task("tb", 0, 1))))).validate() }
        val valid = Project(stages = listOf(a.copy(activities = listOf(task("ta", 0, 1))), b.copy(activities = listOf(task("tb", 0, 1)))))
        assertTrue(ActivityRef("b", "tb") in ActivitySchedule(valid).successorsOf(ActivityRef("a", "ta")))
    }

    @Test fun chronologicalPresentationKeepsUndatedLastAndDoesNotChangeTheCentDistribution() {
        val s = stage("s", null, null).copy(budget = 100_001, activities = listOf(task("late", 10, 11), task("unknown", null, null), task("early", 0, 1)))
        val p = Project(stages = listOf(s)); val schedule = ActivitySchedule(p)
        val before = s.laborAllocation().rows.associate { it.activity.id to it.amount }
        val sorted = schedule.orderedActivities(s)
        assertEquals(listOf("early", "late", "unknown"), sorted.map { it.activity.id })
        assertEquals(before, sorted.associate { it.activity.id to it.amount }); assertEquals("late", p.stages.single().activities.first().id)
    }

    @Test fun backupAndImportRemapStageLinksWithoutReplacingLocalEditsAndDeletionCleansThem() {
        val local = Project(name = "Obra", stages = listOf(stage("local-a").copy(name = "Base")))
        val incoming = Project(name = "Obra", stages = listOf(stage("remote-a").copy(name = "Base"), stage("new-b", previous = listOf("remote-a"))))
        val merged = local.mergeFrom(incoming).project
        assertEquals(listOf("local-a"), merged.stages.last().predecessorStageIds)
        assertEquals(0, merged.mergeFrom(incoming).added)
        val encoded = ProjectCodec.encode(merged); assertEquals(16, JSONObject(encoded).getInt("version")); assertEquals(merged, ProjectCodec.decode(encoded))
        val old = JSONObject(encoded).put("version", 15); val stages = old.getJSONArray("stages")
        repeat(stages.length()) { stages.getJSONObject(it).remove("predecessorStageIds") }
        assertTrue(ProjectCodec.decode(old.toString()).stages.all { it.predecessorStageIds.isEmpty() })
        val removed = merged.copy(stages = merged.stages.drop(1)).withoutDanglingActivityLinks(); removed.validate()
        assertTrue(removed.stages.single().predecessorStageIds.isEmpty())
    }
}
