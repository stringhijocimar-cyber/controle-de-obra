package br.com.obracontrol

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ActivityScheduleTest {
    private val day = LocalDate.of(2026, 11, 1)
    private fun task(id: String, start: Long? = 0, end: Long? = 1, refs: List<ActivityRef> = emptyList()) =
        LaborActivity(id = id, name = id, plannedStart = start?.let(day::plusDays), plannedEnd = end?.let(day::plusDays), predecessors = refs)
    private fun work(vararg tasks: LaborActivity) = Project(name = "Obra", stages = listOf(Stage(id = "s", name = "Elétrica", budget = 90_000, activities = tasks.toList())))
    private fun ref(id: String) = ActivityRef("s", id)

    @Test fun chainsAndParallelPredecessorsKeepDurationAndRespectLaterOwnStart() {
        val p = work(task("A"), task("B", refs = listOf(ref("A"))), task("C", 10, 12, listOf(ref("B"))),
            task("D", refs = listOf(ref("A"), ref("C"))))
        p.validate(); val schedule = ActivitySchedule(p)
        assertEquals(GanttPeriod(day.plusDays(2), day.plusDays(3)), schedule.periods[ref("B")])
        assertEquals(GanttPeriod(day.plusDays(10), day.plusDays(12)), schedule.periods[ref("C")])
        assertEquals(GanttPeriod(day.plusDays(13), day.plusDays(14)), schedule.periods[ref("D")])
        assertEquals(day, p.stages.single().activities[1].plannedStart)
        val changed = p.recordLaborActivity("s", p.stages.single().activities[0].copy(plannedEnd = day.plusDays(20)))
        assertEquals(day.plusDays(21), ActivitySchedule(changed).periods[ref("B")]?.start)
        assertEquals(day.plusDays(26), ActivitySchedule(changed).periods[ref("D")]?.start)
    }

    @Test fun dependenciesWorkAcrossStagesAndUseRecordedFinishWithoutRewritingActuals() {
        val a = task("A").copy(progress = 100, actualEnd = day.plusDays(5))
        val b = task("B", refs = listOf(ref("A"))).copy(actualStart = day)
        val p = Project(stages = listOf(Stage(id = "s", name = "Base", activities = listOf(a)), Stage(id = "t", name = "Acabamento", activities = listOf(b))))
        p.validate()
        assertEquals(GanttPeriod(day.plusDays(6), day.plusDays(7)), ActivitySchedule(p).period("t", "B"))
        assertEquals(day, p.stages[1].activities.single().actualStart)
    }

    @Test fun missingDatesWaitAndUndatedSuccessorBecomesOneDayAfterKnownFinish() {
        val p = work(task("A", null, null), task("B", refs = listOf(ref("A"))))
        assertNull(ActivitySchedule(p).periods[ref("B")])
        val p2 = work(task("A"), task("B", null, null, listOf(ref("A"))))
        assertEquals(GanttPeriod(day.plusDays(2), day.plusDays(2)), ActivitySchedule(p2).periods[ref("B")])
        val actualOnly = work(task("A", null, null).copy(progress = 100, actualEnd = day.plusDays(5)),
            task("B", null, null, listOf(ref("A"))))
        assertNull(ActivitySchedule(actualOnly).periods[ref("A")])
        assertEquals(GanttPeriod(day.plusDays(6), day.plusDays(6)), ActivitySchedule(actualOnly).periods[ref("B")])
    }

    @Test fun cyclesSelfLinksMissingNodesAndDuplicatesAreRejected() {
        listOf(work(task("A", refs = listOf(ref("A")))), work(task("A", refs = listOf(ref("X")))),
            work(task("A", refs = listOf(ref("B"))), task("B", refs = listOf(ref("A")))),
            work(task("A"), task("B", refs = listOf(ref("A"), ref("A"))))).forEach { p ->
            assertThrows(IllegalArgumentException::class.java) { p.validate() }
        }
    }

    @Test fun removingActivityOrStageClearsOnlyTheirLinksAndRestoresBaseline() {
        val p = work(task("A"), task("B", refs = listOf(ref("A"))))
        val removed = p.removeLaborActivity("s", "A")
        assertTrue(removed.stages.single().activities.single().predecessors.isEmpty())
        assertEquals(day, ActivitySchedule(removed).periods[ref("B")]?.start)
        val cross = p.copy(stages = p.stages + Stage(id = "t", name = "Outra", activities = listOf(task("C", refs = listOf(ref("A"))))))
        val stageRemoved = cross.copy(stages = cross.stages.drop(1)).withoutDanglingActivityLinks()
        stageRemoved.validate(); assertTrue(stageRemoved.stages.single().activities.single().predecessors.isEmpty())
    }

    @Test fun backup14KeepsLinksAndBackup13HasNoImplicitDependencies() {
        val p = work(task("A"), task("B", refs = listOf(ref("A"))))
        val encoded = ProjectCodec.encode(p)
        assertEquals(15, JSONObject(encoded).getInt("version")); assertEquals(p, ProjectCodec.decode(encoded))
        val old = JSONObject(encoded).put("version", 13)
        val activities = old.getJSONArray("stages").getJSONObject(0).getJSONArray("activities")
        repeat(activities.length()) { activities.getJSONObject(it).remove("predecessors") }
        assertTrue(ProjectCodec.decode(old.toString()).stages.single().activities.all { it.predecessors.isEmpty() })
    }

    @Test fun mergeRemapsBothEndsByStageAndActivityNameAndIsIdempotent() {
        val local = work(task("local-a").copy(name = "Preparação"))
        val incoming = Project(name = "Obra", stages = listOf(Stage(id = "remote-stage", name = "Elétrica", activities = listOf(
            task("remote-a").copy(name = "Preparação"), task("remote-b", refs = listOf(ActivityRef("remote-stage", "remote-a")))))))
        val merged = local.mergeFrom(incoming)
        assertEquals(listOf(ref("local-a")), merged.project.stages.single().activities.last().predecessors)
        assertEquals(1, merged.added); assertEquals(0, merged.project.mergeFrom(incoming).added)
    }

    @Test fun ganttAgendaAndFinanceShareResolvedDatesWithoutDuplicatingPaymentsOrBudget() {
        val p = work(task("A"), task("B", refs = listOf(ref("A")))).copy(payments = listOf(Payment(targetId = "s", amount = 30_000, date = day)))
        val balance = Balance(p)
        val row = p.ganttRows(day, LaborSpendCalendar(p, balance)).single()
        assertEquals(day.plusDays(3), row.totalPeriod?.end)
        assertEquals(day.plusDays(3), WorkAgenda(p, balance, day).entries.first { it.activityId == "B" }.date)
        assertEquals(90_000L, balance.laborForecast); assertEquals(30_000L, balance.laborPaid)
        assertEquals(60_000L, balance.laborToPay); assertEquals(2, p.stages.single().laborAllocation().rows.size)
    }
}
