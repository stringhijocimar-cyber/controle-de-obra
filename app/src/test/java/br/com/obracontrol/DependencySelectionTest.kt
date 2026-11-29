package br.com.obracontrol

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DependencySelectionTest {
    private val day = LocalDate.of(2026, 11, 29)
    private fun example() = Project(stages = listOf(
        Stage(id = "prep", name = "Preparação", budget = 100_001, plannedStart = day, plannedEnd = day.plusDays(1), dueDate = day.plusDays(20),
            activities = listOf(LaborActivity(id = "a", name = "Conferir", plannedStart = day, plannedEnd = day),
                LaborActivity(id = "b", name = "Preparar", plannedStart = day.plusDays(1), plannedEnd = day.plusDays(1), predecessors = listOf(ActivityRef("prep", "a"))))),
        Stage(id = "mount", name = "Montagem", budget = 120_001, plannedStart = day, plannedEnd = day.plusDays(3), dueDate = day.plusDays(21),
            activities = listOf(LaborActivity(id = "a", name = "Montar", plannedStart = day, plannedEnd = day.plusDays(1)),
                LaborActivity(id = "b", name = "Acabar", plannedStart = day.plusDays(2), plannedEnd = day.plusDays(3), predecessors = listOf(ActivityRef("mount", "a"))))),
    ), purchases = listOf(
        Purchase(id = "p", name = "Aço e fixadores", stageId = "prep", total = 50_000, deliveryExpected = day.plusDays(5), dueDate = day.plusDays(10)),
        Purchase(id = "q", name = "Vidro sob medida", nature = CostNature.SERVICE, total = 80_000, deliveryExpected = day.plusDays(7), dueDate = day.plusDays(11)),
        Purchase(id = "r", name = "Aço e fixadores", stageId = "mount", total = 15_000, deliveryExpected = day.plusDays(6), dueDate = day.plusDays(12)),
    ), payments = listOf(Payment(id = "pay", targetId = "mount", amount = 3_000, date = day)),
        scheduledPayments = listOf(ScheduledPayment(id = "parcel", kind = CostKind.MATERIAL, targetId = "q", amount = 20_000, date = day.plusDays(4))))

    @Test fun typeStageAndAccentInsensitiveSearchDistinguishOriginalRecordsWithTheSameName() {
        val p = example()
        val options = p.startDependencyOptions("mount", "a")
        assertEquals(DependencyType.entries.toSet(), options.map { it.type }.toSet())
        assertEquals(listOf("p"), options.filteredDependencies(DependencyType.MATERIAL, "prep", "ACO fixadores").map { it.purchaseId })
        assertEquals(listOf("r"), options.filteredDependencies(DependencyType.MATERIAL, "mount", "aço").map { it.purchaseId })
        assertEquals(listOf("q"), options.filteredDependencies(DependencyType.SERVICE, NO_DEPENDENCY_STAGE, "vidro").map { it.purchaseId })
        assertTrue(options.filteredDependencies(DependencyType.LABOR, "prep", "preparacao").all { it.previousActivity?.stageId == "prep" })
        assertTrue(options.filteredDependencies(DependencyType.SERVICE, "prep", "").isEmpty())
        assertEquals(2, options.filteredDependencies(DependencyType.MATERIAL, "", "aço").size)
    }

    @Test fun reverseLinkSharesOnePurchaseAcrossStageAndActivityAndReceiptUpdatesBothForecasts() {
        val p = example()
        val targets = listOf(DeliveryLaborTarget("mount"), DeliveryLaborTarget("prep", "b"))
        val linked = p.linkDeliveryToLabor("p", targets)
        assertEquals(targets.toSet(), linked.deliveryLaborTargets("p").toSet())
        assertEquals(day.plusDays(5), ActivitySchedule(linked).period("mount", "a")?.start)
        assertEquals(day.plusDays(5), ActivitySchedule(linked).period("prep", "b")?.start)
        assertEquals(p.purchases, linked.purchases)
        val received = linked.applyPurchaseDelivery(PurchaseDeliveryChange("p", day.plusDays(5), day.plusDays(2), 100))
        assertEquals(day.plusDays(2), ActivitySchedule(received).period("mount", "a")?.start)
        assertEquals(day.plusDays(2), ActivitySchedule(received).period("prep", "b")?.start)
        assertEquals(p.payments, received.payments)
        assertEquals(p.scheduledPayments, received.scheduledPayments)
        assertEquals(CostPaymentCalendar(p).entries, CostPaymentCalendar(received).entries)
        assertEquals(Balance(p).total, Balance(received).total)
        assertEquals(p.stages.map { it.activities.map { row -> row.plannedStart to row.plannedEnd } }, received.stages.map { it.activities.map { row -> row.plannedStart to row.plannedEnd } })
        assertEquals(received, ProjectCodec.decode(ProjectCodec.encode(received)))
    }

    @Test fun removingOneDeliveryKeepsOtherDeliveriesActivitiesAndFinancialRecordsExactly() {
        val base = example()
        val p = base.copy(stages = base.stages.map { stage -> if (stage.id == "mount") stage.copy(requiredPurchaseIds = listOf("q"),
            activities = stage.activities.map { if (it.id == "b") it.copy(requiredPurchaseIds = listOf("r")) else it }) else stage })
        val linked = p.linkDeliveryToLabor("p", listOf(DeliveryLaborTarget("mount"), DeliveryLaborTarget("mount", "b")))
        assertEquals(p, linked.linkDeliveryToLabor("p", emptyList()))
        assertEquals("prep", linked.purchases.first().stageId)
        assertEquals(p.stages.last().laborAllocation().rows.map { it.amount }, linked.stages.last().laborAllocation().rows.map { it.amount })
    }

    @Test fun commonSelectionSavesStageAndActivitySourcesWithoutReplacingTheirDatesOrAllocations() {
        val p = example()
        val stageLinked = p.recordStartDependencies("mount", null, listOf("prep"), listOf("p"))
        assertEquals(day.plusDays(5), ActivitySchedule(stageLinked).stagePeriods["mount"]?.start)
        val linked = stageLinked.recordStartDependencies("mount", "a", listOf(ActivityRef("prep", "a").key), listOf("q"))
        assertEquals(day.plusDays(7), ActivitySchedule(linked).period("mount", "a")?.start)
        assertEquals(p.stages.last().activities.first().plannedStart, linked.stages.last().activities.first().plannedStart)
        assertEquals(p.stages.last().laborAllocation().rows.map { it.amount }, linked.stages.last().laborAllocation().rows.map { it.amount })
        assertEquals(p.payments, linked.payments)
        assertEquals(p.scheduledPayments, linked.scheduledPayments)
        assertEquals(p.purchases, linked.purchases)
    }

    @Test fun pickerOmitsSelfAndSuccessorsAndSavingRejectsCyclesAndStaleReferences() {
        val p = example().recordStartDependencies("mount", null, listOf("prep"), emptyList())
        assertTrue(p.startDependencyOptions("prep").none { it.type == DependencyType.LABOR })
        val tasks = p.startDependencyOptions("mount", "a").mapNotNull { it.previousActivity }
        assertFalse(ActivityRef("mount", "a") in tasks)
        assertFalse(ActivityRef("mount", "b") in tasks)
        assertThrows(IllegalArgumentException::class.java) { p.recordStartDependencies("prep", null, listOf("mount"), emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { p.recordStartDependencies("mount", "a", listOf("missing"), emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { p.recordStartDependencies("mount", null, emptyList(), listOf("absent")) }
    }

    @Test fun reverseSelectionRejectsMissingAndRepeatedTargetsAndOwnerLimits() {
        val p = example()
        assertThrows(IllegalArgumentException::class.java) { p.linkDeliveryToLabor("missing", emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { p.linkDeliveryToLabor("p", listOf(DeliveryLaborTarget("missing"))) }
        assertThrows(IllegalArgumentException::class.java) { p.linkDeliveryToLabor("p", listOf(DeliveryLaborTarget("mount", "missing"))) }
        assertThrows(IllegalArgumentException::class.java) { p.linkDeliveryToLabor("p", List(2) { DeliveryLaborTarget("mount") }) }
        assertThrows(IllegalArgumentException::class.java) { p.recordStartDependencies("mount", null, emptyList(), listOf("p", "p")) }
        val others = (0 until 50).map { Purchase(id = "other-$it", name = "Material $it", total = 100) }
        val full = p.copy(purchases = p.purchases + others, stages = p.stages.map { if (it.id == "mount") it.copy(requiredPurchaseIds = others.map(Purchase::id)) else it })
        full.validate()
        assertThrows(IllegalArgumentException::class.java) { full.linkDeliveryToLabor("p", listOf(DeliveryLaborTarget("mount"))) }
        assertTrue(full.deliveryLaborTargets("p").isEmpty())
    }
}
