package br.com.obracontrol

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CriticalPathTest {
    private val day = LocalDate.of(2026, 11, 29)
    private fun stage(id: String, days: Long, previous: List<String> = emptyList()) = Stage(id = id, name = id,
        plannedStart = day, plannedEnd = day.plusDays(days - 1), predecessorStageIds = previous)
    private fun path(stages: List<Stage>, purchases: List<Purchase> = emptyList()) = CriticalPath(ActivitySchedule(Project(stages = stages, purchases = purchases)))

    @Test fun forwardAndBackwardPassFindTheLongestBranchAndPositiveFloat() {
        val p = path(listOf(stage("a", 2), stage("b", 3, listOf("a")), stage("c", 1, listOf("a")), stage("d", 2, listOf("b", "c")), stage("e", 2)))
        assertTrue(p.complete); assertEquals(day.plusDays(6), p.finish)
        assertEquals(setOf("a", "b", "d"), p.criticalStages)
        assertEquals(2L, p.slackDays[stageFinishKey("c")]); assertEquals(5L, p.slackDays[stageFinishKey("e")])
        assertTrue(p.binding(stageFinishKey("b"), stageReleaseKey("d")))
        assertFalse(p.binding(stageFinishKey("c"), stageReleaseKey("d")))
    }

    @Test fun equalParallelBranchesAreBothCriticalRatherThanSelectingAnArbitraryOne() {
        val p = path(listOf(stage("a", 2), stage("b", 3, listOf("a")), stage("c", 3, listOf("a")), stage("d", 2, listOf("b", "c"))))
        assertEquals(setOf("a", "b", "c", "d"), p.criticalStages)
    }

    @Test fun requiredDeliveryIsAZeroDurationMilestoneAndConfirmedReceiptIsNotOutstandingWork() {
        val stages = listOf(stage("a", 2).copy(requiredPurchaseIds = listOf("p")), stage("b", 2, listOf("a")))
        val material = Purchase(id = "p", name = "Vidro", deliveryExpected = day.plusDays(4))
        val p = path(stages, listOf(material))
        assertEquals(setOf("p"), p.criticalMaterials); assertEquals(0L, p.items.first().durationDays)
        assertEquals(day.plusDays(7), p.finish)
        val received = path(stages, listOf(material.copy(receivedDate = day.plusDays(3))))
        assertTrue(received.criticalMaterials.isEmpty()); assertEquals(day.plusDays(6), received.finish)
    }

    @Test fun activitiesHaveIndividualFloatsWhileTheStageIsOnlyTheSummary() {
        val a = LaborActivity(id = "a", name = "Longa", plannedStart = day, plannedEnd = day.plusDays(2))
        val b = LaborActivity(id = "b", name = "Curta", plannedStart = day, plannedEnd = day)
        val s = Stage(id = "s", name = "Etapa", activities = listOf(b, a))
        val p = path(listOf(s, stage("next", 2, listOf("s"))))
        assertEquals(setOf(ActivityRef("s", "a")), p.criticalActivities)
        assertEquals(2L, p.activitySlack("s", "b")); assertEquals(0L, p.activitySlack("s", "a"))
        assertEquals(1, p.items.count { it.stageId == "s" })
    }

    @Test fun missingDatesAndAssumedOneDayDurationsAreExplicitlyPartial() {
        val missing = path(listOf(stage("a", 2), Stage(id = "unknown", name = "A definir")))
        assertFalse(missing.complete); assertTrue(missing.summary.contains("parcial"))
        val assumed = path(listOf(Stage(id = "s", name = "Sem duração", requiredPurchaseIds = listOf("p"))),
            listOf(Purchase(id = "p", name = "Entrega", deliveryExpected = day)))
        assertFalse(assumed.complete); assertTrue(assumed.unresolved.any { it.stageId == "s" })
        assertFalse(path(emptyList()).summary.isBlank())
    }

    @Test fun completedStageUsesItsRealFinishAndIsNotMarkedCritical() {
        val a = stage("a", 20).copy(progress = 100, actualStart = day, actualEnd = day.plusDays(1))
        val p = path(listOf(a, stage("b", 2, listOf("a"))))
        assertEquals(setOf("b"), p.criticalStages); assertEquals(day.plusDays(3), p.finish)
    }

    @Test fun aCriticalDeliveryDoesNotMakeEveryDependentActivityOrLinkCritical() {
        val long = LaborActivity(id = "long", name = "Montagem", plannedStart = day, plannedEnd = day.plusDays(3), requiredPurchaseIds = listOf("p"))
        val short = LaborActivity(id = "short", name = "Conferência", plannedStart = day, plannedEnd = day, requiredPurchaseIds = listOf("p"))
        val p = path(listOf(Stage(id = "s", name = "Etapa", activities = listOf(short, long))),
            listOf(Purchase(id = "p", name = "Entrega", deliveryExpected = day.plusDays(4))))
        assertTrue("p" in p.criticalMaterials)
        assertTrue(p.binding(materialScheduleKey("p"), ActivityRef("s", "long").rowKey))
        assertFalse(p.binding(materialScheduleKey("p"), ActivityRef("s", "short").rowKey))
        assertTrue(p.deliveryCriticalForStage("p", "s"))
    }
}
