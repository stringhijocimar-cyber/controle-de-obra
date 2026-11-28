package br.com.obracontrol

import java.time.LocalDate

internal data class PurchaseDeliveryChange(
    val purchaseId: String,
    val expected: LocalDate?,
    val received: LocalDate?,
    val progress: Int,
)

/** Delivery edits reuse the purchase identity; financial records keep their own dates and IDs. */
internal fun Project.applyPurchaseDelivery(change: PurchaseDeliveryChange): Project {
    val order = requireNotNull(purchases.firstOrNull { it.id == change.purchaseId }) { "Compra não encontrada." }
    require(change.progress in 0..100) { "Informe o recebimento de 0 a 100%." }
    return recordPurchase(order.copy(deliveryExpected = change.expected, receivedDate = change.received,
        receivedProgress = if (change.received != null) 100 else change.progress))
}

internal fun Project.linkGanttPurchase(purchaseId: String, stageId: String): Project {
    require(stages.any { it.id == stageId }) { "Etapa não encontrada." }
    val order = requireNotNull(purchases.firstOrNull { it.id == purchaseId }) { "Compra não encontrada." }
    require(order.stageId == null || order.stageId == stageId) { "Esta compra já está vinculada a outra etapa." }
    return recordPurchase(order.copy(stageId = stageId))
}
