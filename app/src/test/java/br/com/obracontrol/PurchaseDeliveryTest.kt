package br.com.obracontrol

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.math.BigDecimal

class PurchaseDeliveryTest {
    private val day = LocalDate.of(2026, 11, 28)
    private val stage = Stage(name = "Bancada", progress = 40, plannedStart = day.minusDays(5), plannedEnd = day.plusDays(14))
    private val order = Purchase(name = "Pedra São Gabriel", stageId = stage.id, total = 120_000,
        deliveryExpected = day.plusDays(3), dueDate = day.plusDays(5), installmentCount = 2,
        lines = listOf(PurchaseLine(name = "Tampo", quantity = BigDecimal.ONE, unitPrice = 120_000)))
    private val paid = Payment(kind = CostKind.MATERIAL, targetId = order.id, amount = 20_000, date = day.minusDays(1))
    private val project = Project(stages = listOf(stage), purchases = listOf(order), payments = listOf(paid),
        scheduledPayments = buildPaymentSchedule(CostKind.MATERIAL, order.id, 120_000, 2, day.plusDays(5), true))

    @Test fun changingExpectedDeliveryMovesTheSameAgendaEntryAndGanttMarkerWithoutMovingMoney() {
        val changed = project.applyPurchaseDelivery(PurchaseDeliveryChange(order.id, day.plusDays(12), null, 25))
        val agenda = WorkAgenda(changed, Balance(changed), day)
        assertEquals(day.plusDays(12), agenda.entries.single { it.kind == AgendaKind.DELIVERY }.date)
        assertEquals(order.id, agenda.entries.single { it.kind == AgendaKind.DELIVERY }.targetId)
        val delivery = changed.ganttRows(day, LaborSpendCalendar(changed, Balance(changed))).single().deliveries.single()
        assertEquals(order.id, delivery.id)
        assertEquals(day.plusDays(12), delivery.expected)
        assertEquals(25, delivery.progress)
        assertEquals(project.payments, changed.payments)
        assertEquals(project.scheduledPayments, changed.scheduledPayments)
        assertEquals(CostPaymentCalendar(project).entries, CostPaymentCalendar(changed).entries)
        assertEquals(order.lines, changed.purchases.single().lines)
        assertEquals(order.dueDate, changed.purchases.single().dueDate)
    }

    @Test fun receiptCompletesThePhysicalProgressAndKeepsThePaymentOutstanding() {
        val changed = project.applyPurchaseDelivery(PurchaseDeliveryChange(order.id, order.deliveryExpected, day, 0))
        assertEquals(100, changed.purchases.single().receivedPercent)
        assertEquals(70.0, changed.stageProgress(stage).general, 0.001)
        assertTrue(WorkAgenda(changed, Balance(changed), day).entries.none { it.kind == AgendaKind.DELIVERY })
        assertEquals(100_000L, Balance(changed).materialOutstanding(changed.purchases.single()))
        assertEquals(project.payments, changed.payments)
        assertEquals(project.scheduledPayments, changed.scheduledPayments)
        assertEquals(changed, ProjectCodec.decode(ProjectCodec.encode(changed)))
    }

    @Test fun reopeningReceiptRestoresTheDeliveryCommitmentAndDoesNotUndoPayments() {
        val complete = project.applyPurchaseDelivery(PurchaseDeliveryChange(order.id, order.deliveryExpected, day, 100))
        val reopened = complete.applyPurchaseDelivery(PurchaseDeliveryChange(order.id, order.deliveryExpected, null, 30))
        assertNull(reopened.purchases.single().receivedDate)
        assertEquals(30, reopened.purchases.single().receivedPercent)
        assertEquals(1, WorkAgenda(reopened, Balance(reopened), day).entries.count { it.kind == AgendaKind.DELIVERY })
        assertEquals(project.payments, reopened.payments)
        assertEquals(project.scheduledPayments, reopened.scheduledPayments)
    }

    @Test fun linkingAnExistingPurchaseKeepsItsItemsPaymentsAndIdentityAndIsIdempotent() {
        val unlinked = project.copy(purchases = listOf(order.copy(stageId = null)))
        val linked = unlinked.linkGanttPurchase(order.id, stage.id)
        assertEquals(project, linked)
        assertEquals(linked, linked.linkGanttPurchase(order.id, stage.id))
        assertEquals(1, linked.purchases.size)
        assertEquals(1, linked.payments.size)
        assertEquals(linked, ProjectCodec.decode(ProjectCodec.encode(linked)))
    }

    @Test fun missingTargetsInvalidPercentagesAndMovingAnotherStagesPurchaseAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { project.applyPurchaseDelivery(PurchaseDeliveryChange("missing", day, null, 20)) }
        listOf(-1, 101).forEach { percent ->
            assertThrows(IllegalArgumentException::class.java) { project.applyPurchaseDelivery(PurchaseDeliveryChange(order.id, day, null, percent)) }
        }
        assertThrows(IllegalArgumentException::class.java) { project.linkGanttPurchase(order.id, "missing") }
        assertThrows(IllegalArgumentException::class.java) { project.linkGanttPurchase("missing", stage.id) }
        val other = Stage(name = "Outra etapa")
        assertThrows(IllegalArgumentException::class.java) { project.copy(stages = listOf(stage, other)).linkGanttPurchase(order.id, other.id) }
        assertEquals(0, order.receivedPercent)
    }
}
