package br.com.obracontrol

import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS

/** References share the original purchase and receipt; they never create another cost. */
internal data class MaterialAvailability(val purchases: List<Purchase>) {
    val date: LocalDate? get() = purchases.takeIf { it.isNotEmpty() && it.all { order -> order.availabilityDate != null } }
        ?.maxOf { it.availabilityDate!! }
    val confirmed get() = purchases.isNotEmpty() && purchases.all { it.receivedDate != null }
    val text: String get() = when {
        purchases.isEmpty() -> "Sem entrega obrigatória"
        confirmed -> "Recebimento confirmado · ${date.dateOr()}"
        date == null -> "Aguardando entrega · data a definir"
        else -> "Aguardando entrega · previsão ${date.dateOr()}"
    }
}

internal val Purchase.availabilityDate get() = receivedDate ?: deliveryExpected
internal val Stage.hasRequiredDeliveries get() = requiredPurchaseIds.isNotEmpty() || activities.any { it.requiredPurchaseIds.isNotEmpty() }
internal fun Purchase.availabilityText(): String = when {
    receivedDate != null -> "Recebido em ${receivedDate.dateText()}"
    receivedPercent == 100 -> "100% recebido · data real a confirmar · previsão ${deliveryExpected.dateOr()}"
    else -> "${receivedPercent}% recebido · previsão ${deliveryExpected.dateOr()}"
}

internal fun Project.materialAvailability(stage: Stage, activity: LaborActivity? = null,
    byId: Map<String, Purchase> = purchases.associateBy { it.id }): MaterialAvailability {
    fun checked(ids: List<String>) {
        require(ids.size <= 50 && ids.distinct().size == ids.size) { "Use até 50 entregas necessárias, sem repetir." }
    }
    checked(stage.requiredPurchaseIds)
    activity?.let { checked(it.requiredPurchaseIds) }
    return MaterialAvailability((stage.requiredPurchaseIds + activity?.requiredPurchaseIds.orEmpty()).distinct().map {
        requireNotNull(byId[it]) { "Uma entrega necessária à mão de obra não existe mais." }
    })
}

internal fun Project.ganttPurchases(stage: Stage): List<Purchase> {
    val required = (stage.requiredPurchaseIds + stage.activities.flatMap { it.requiredPurchaseIds }).toSet()
    return purchases.filter { it.stageId == stage.id || it.id in required }
}

internal fun deliveryRowKey(stageId: String, purchaseId: String) = "delivery/${stageId.length}:$stageId$purchaseId"

/** Arrival is a milestone, so work can start on that day. The saved baseline stays intact. */
internal fun constrainedPeriod(baseline: GanttPeriod?, earliest: LocalDate?): GanttPeriod? {
    if (earliest == null) return baseline
    return runCatching {
        val start = maxOf(baseline?.start ?: earliest, earliest)
        GanttPeriod(start, start.plusDays(baseline?.let { DAYS.between(it.start, it.end) } ?: 0))
    }.getOrElse { throw IllegalArgumentException("As datas dos vínculos ultrapassam o calendário permitido.") }
}
