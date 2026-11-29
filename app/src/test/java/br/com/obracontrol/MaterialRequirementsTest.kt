package br.com.obracontrol

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MaterialRequirementsTest {
    private val day = LocalDate.of(2026, 11, 29)
    private val order = Purchase(id = "p", name = "Pedra São Gabriel", total = 120_000, deliveryExpected = day.plusDays(5), dueDate = day.plusDays(12))
    private fun activity(id: String = "a") = LaborActivity(id = id, name = "Instalar $id", plannedStart = day, plannedEnd = day.plusDays(2))
    private fun stage(vararg activities: LaborActivity) = Stage(id = "s", name = "Bancada", budget = 90_000,
        plannedStart = day, plannedEnd = day.plusDays(2), activities = activities.toList())
    private fun work(stage: Stage) = Project(name = "Obra", stages = listOf(stage), purchases = listOf(order))

    @Test fun stageDeliveryAppliesToEveryTaskAndStageWithoutTasksOnTheArrivalDay() {
        val s = stage(activity(), activity("b")).copy(requiredPurchaseIds = listOf("p"))
        val p = work(s); p.validate()
        val dates = GanttPeriod(day.plusDays(5), day.plusDays(7))
        assertEquals(listOf(dates, dates), ActivitySchedule(p).periods.values.toList())
        assertEquals(dates, ActivitySchedule(p).stagePeriods["s"])
        val noTasks = work(stage().copy(requiredPurchaseIds = listOf("p")))
        assertEquals(dates, ActivitySchedule(noTasks).stagePeriods["s"])
        assertEquals(day, p.stages.single().plannedStart)
    }

    @Test fun individualTaskCombinesInheritedDeliveryItsOwnDeliveryAndPreviousTask() {
        val a = activity().copy(progress = 100, actualEnd = day.plusDays(8))
        val b = activity("b").copy(requiredPurchaseIds = listOf("q"), predecessors = listOf(ActivityRef("s", "a")))
        val s = stage(a, b).copy(requiredPurchaseIds = listOf("p"))
        val q = order.copy(id = "q", name = "Fabricação externa", nature = CostNature.SERVICE, deliveryExpected = day.plusDays(7))
        val p = work(s).copy(purchases = listOf(order, q))
        p.validate()
        assertEquals(GanttPeriod(day.plusDays(9), day.plusDays(11)), ActivitySchedule(p).period("s", "b"))
        assertEquals(2, p.materialAvailability(s, b).purchases.size)
        assertTrue(ActivitySchedule(p).dependencyText(s, b).contains("Entrega: Fabricação externa"))
        val laterOwn = p.recordLaborActivity("s", b.copy(plannedStart = day.plusDays(20), plannedEnd = day.plusDays(22)))
        assertEquals(day.plusDays(20), ActivitySchedule(laterOwn).period("s", "b")?.start)
    }

    @Test fun editingTheOriginalReceiptMovesTheForecastAndItsSuccessorsWithoutChangingActualsOrMoney() {
        val a = activity().copy(requiredPurchaseIds = listOf("p"), actualStart = day.minusDays(1))
        val b = activity("b").copy(predecessors = listOf(ActivityRef("s", "a")))
        val p = work(stage(a, b).copy(dueDate = day.plusDays(30))).copy(payments = listOf(Payment(id = "pay", targetId = "s", amount = 30_000, date = day)),
            scheduledPayments = listOf(ScheduledPayment(id = "parcel", kind = CostKind.MATERIAL, targetId = "p", amount = 120_000, date = day.plusDays(12))))
        val updated = p.applyPurchaseDelivery(PurchaseDeliveryChange("p", day.plusDays(5), day.plusDays(10), 100))
        val schedule = ActivitySchedule(updated)
        assertEquals(day.plusDays(10), schedule.period("s", "a")?.start)
        assertEquals(day.plusDays(13), schedule.period("s", "b")?.start)
        assertEquals(day.minusDays(1), updated.stages.single().activities.first().actualStart)
        assertEquals(p.stages, updated.stages); assertEquals(p.payments, updated.payments)
        assertEquals(p.scheduledPayments, updated.scheduledPayments)
        assertEquals(CostPaymentCalendar(p).entries, CostPaymentCalendar(updated).entries)
        assertEquals(Balance(p).total, Balance(updated).total)
    }

    @Test fun missingDeliveryDatesStayUndefinedAndPartialReceiptsDoNotConfirmAvailability() {
        val s = stage(activity()).copy(requiredPurchaseIds = listOf("p"))
        val partial = work(s).copy(purchases = listOf(order.copy(receivedProgress = 30)))
        assertFalse(partial.materialAvailability(s).confirmed)
        assertEquals(day.plusDays(5), ActivitySchedule(partial).period("s", "a")?.start)
        val unknown = partial.copy(purchases = listOf(order.copy(deliveryExpected = null, receivedProgress = 30)))
        assertNull(ActivitySchedule(unknown).period("s", "a"))
        assertNull(ActivitySchedule(unknown).stagePeriods["s"])
        assertNull(WorkAgenda(unknown, Balance(unknown), day).entries.first { it.kind == AgendaKind.STAGE }.date)
        val percentageOnly = unknown.copy(purchases = listOf(order.copy(deliveryExpected = null, receivedProgress = 100)))
        assertFalse(percentageOnly.materialAvailability(s).confirmed)
        assertNull(ActivitySchedule(percentageOnly).period("s", "a"))
        assertTrue(percentageOnly.purchases.single().availabilityText().contains("data real a confirmar"))
    }

    @Test fun earlierConfirmedReceiptCanBringWorkForwardButNeverBeforeItsOwnStart() {
        val s = stage(activity()).copy(requiredPurchaseIds = listOf("p"))
        val early = work(s).copy(purchases = listOf(order.copy(receivedDate = day.plusDays(1))))
        assertEquals(day.plusDays(1), ActivitySchedule(early).period("s", "a")?.start)
        assertTrue(early.materialAvailability(s).confirmed)
        val beforeBaseline = early.copy(purchases = listOf(order.copy(receivedDate = day.minusDays(2))))
        assertEquals(day, ActivitySchedule(beforeBaseline).period("s", "a")?.start)
    }

    @Test fun onlyTheUnspecifiedLaborPaymentEstimateFollowsTheResolvedFinish() {
        val s = stage(activity()).copy(requiredPurchaseIds = listOf("p"))
        val p = work(s)
        val estimate = p.costPaymentPositions(CostKind.LABOR, "s").single()
        assertTrue(estimate.estimatedDate); assertEquals(day.plusDays(7), estimate.date)
        val delayed = p.applyPurchaseDelivery(PurchaseDeliveryChange("p", day.plusDays(10), null, 20))
        assertEquals(day.plusDays(12), delayed.costPaymentPositions(CostKind.LABOR, "s").single().date)
        val explicit = delayed.copy(stages = listOf(s.copy(dueDate = day.plusDays(1))))
        assertEquals(day.plusDays(1), explicit.costPaymentPositions(CostKind.LABOR, "s").single().date)
        assertFalse(explicit.costPaymentPositions(CostKind.LABOR, "s").single().estimatedDate)
        val parcel = ScheduledPayment(kind = CostKind.LABOR, targetId = "s", amount = 90_000, date = day.plusDays(2))
        val planned = delayed.copy(scheduledPayments = listOf(parcel))
        assertEquals(day.plusDays(2), planned.costPaymentPositions(CostKind.LABOR, "s").single().date)
        val unknown = delayed.applyPurchaseDelivery(PurchaseDeliveryChange("p", null, null, 20))
        assertNull(unknown.costPaymentPositions(CostKind.LABOR, "s").single().date)
        assertEquals(p.stages.single().plannedEnd, delayed.stages.single().plannedEnd)
        assertEquals(Balance(p).total, Balance(delayed).total)
    }

    @Test fun referencesAcrossStagesShareOnePurchaseAndTheLaborBarUsesItsResolvedDates() {
        val s = stage(activity()).copy(requiredPurchaseIds = listOf("p"))
        val other = Stage(id = "t", name = "Compras da bancada", requiredPurchaseIds = listOf("p"), plannedStart = day, plannedEnd = day.plusDays(1))
        val p = work(s).copy(stages = listOf(s, other), purchases = listOf(order.copy(stageId = "t")))
        p.validate()
        assertEquals(listOf("p"), p.ganttPurchases(s).map { it.id })
        assertEquals(listOf("p"), p.ganttPurchases(other).map { it.id })
        assertEquals(120_000L, Balance(p).materialForecast)
        assertEquals(1, p.stageProgress(s).materialCount)
        val rows = p.ganttRows(day, LaborSpendCalendar(p, Balance(p)))
        assertEquals(day.plusDays(5), rows.first().progressBars(p.stageProgress(s)).single { it.part == GanttPart.LABOR }.period?.start)
        assertEquals(day.plusDays(7), WorkAgenda(p, Balance(p), day).entries.first { it.kind == AgendaKind.STAGE && it.targetId == "s" }.date)
        assertNotEquals(deliveryRowKey("s", "p"), deliveryRowKey("t", "p"))
    }

    @Test fun backup15RoundTripsWhileBackup14HasNoImplicitRequiredDelivery() {
        val p = work(stage(activity().copy(requiredPurchaseIds = listOf("p"))).copy(requiredPurchaseIds = listOf("p")))
        val encoded = ProjectCodec.encode(p)
        assertEquals(16, JSONObject(encoded).getInt("version")); assertEquals(p, ProjectCodec.decode(encoded))
        val old = JSONObject(encoded).put("version", 14)
        val s = old.getJSONArray("stages").getJSONObject(0); s.remove("requiredPurchaseIds")
        s.getJSONArray("activities").getJSONObject(0).remove("requiredPurchaseIds")
        val restored = ProjectCodec.decode(old.toString()).stages.single()
        assertTrue(restored.requiredPurchaseIds.isEmpty()); assertTrue(restored.activities.single().requiredPurchaseIds.isEmpty())
    }

    @Test fun invalidAndDuplicateReferencesAreRejectedAndDeletingThePurchaseCleansBothLevels() {
        val p = work(stage(activity().copy(requiredPurchaseIds = listOf("p"))).copy(requiredPurchaseIds = listOf("p")))
        assertThrows(IllegalArgumentException::class.java) { work(stage().copy(requiredPurchaseIds = listOf("absent"))).validate() }
        assertThrows(IllegalArgumentException::class.java) { work(stage(activity().copy(requiredPurchaseIds = listOf("p", "p")))).validate() }
        assertThrows(IllegalArgumentException::class.java) { work(stage().copy(requiredPurchaseIds = List(51) { "p" })).validate() }
        val removed = p.copy(purchases = emptyList()).withoutDanglingActivityLinks(); removed.validate()
        assertTrue(removed.stages.single().requiredPurchaseIds.isEmpty()); assertTrue(removed.stages.single().activities.single().requiredPurchaseIds.isEmpty())
        assertEquals(day, ActivitySchedule(removed).period("s", "a")?.start)
    }

    @Test fun importRemapsDeliveryIdsForNewStagesAndTasksAndKeepsLocalChoices() {
        val local = work(stage(activity().copy(requiredPurchaseIds = emptyList())))
        val incomingOrder = order.copy(id = "remote-p")
        val incomingStage = stage(activity().copy(id = "remote-a", requiredPurchaseIds = listOf("remote-p")),
            activity("b").copy(requiredPurchaseIds = listOf("remote-p"))).copy(id = "remote-s", requiredPurchaseIds = listOf("remote-p"))
        val incoming = Project(name = "Obra", stages = listOf(incomingStage,
            Stage(id = "new", name = "Outra etapa", requiredPurchaseIds = listOf("remote-p"))), purchases = listOf(incomingOrder))
        val merged = local.mergeFrom(incoming).project
        assertTrue(merged.stages.first().requiredPurchaseIds.isEmpty())
        assertTrue(merged.stages.first().activities.first().requiredPurchaseIds.isEmpty())
        assertEquals(listOf("p"), merged.stages.first().activities.last().requiredPurchaseIds)
        assertEquals(listOf("p"), merged.stages.last().requiredPurchaseIds)
        assertEquals(1, merged.purchases.size); assertEquals(0, merged.mergeFrom(incoming).added)
    }
}
