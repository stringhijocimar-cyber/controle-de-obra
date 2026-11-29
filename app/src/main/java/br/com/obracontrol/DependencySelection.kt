package br.com.obracontrol

import java.text.Normalizer
import java.util.Locale

internal enum class DependencyType(val label: String) {
    MATERIAL("Material"), SERVICE("Serviço"), LABOR("Mão de obra"),
}

internal data class DependencyOption(
    val key: String,
    val type: DependencyType,
    val stageId: String?,
    val stageName: String,
    val title: String,
    val detail: String,
    val purchaseId: String? = null,
    val previousStageId: String? = null,
    val previousActivity: ActivityRef? = null,
)

internal fun deliveryOptionKey(id: String) = "delivery/$id"
internal fun stageOptionKey(id: String) = "stage/$id"
internal const val NO_DEPENDENCY_STAGE = "@without-stage"

private fun String.searchable(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

internal fun List<DependencyOption>.filteredDependencies(type: DependencyType?, stage: String, query: String): List<DependencyOption> {
    val words = query.searchable().split(Regex("\\s+")).filter(String::isNotBlank)
    return filter { option ->
        (type == null || type == option.type) &&
            (stage.isBlank() || (option.stageId ?: NO_DEPENDENCY_STAGE) == stage) &&
            words.all { it in "${option.title} ${option.stageName} ${option.type.label} ${option.detail}".searchable() }
    }
}

/** IDs identify the original records; filtering never changes a saved dependency. */
internal fun Project.startDependencyOptions(stageId: String, activityId: String? = null): List<DependencyOption> {
    val schedule = ActivitySchedule(this)
    val stagesById = stages.associateBy { it.id }
    val deliveries = purchases.sortedWith(compareBy(nullsLast()) { it.availabilityDate }).map { order ->
        DependencyOption(deliveryOptionKey(order.id), if (order.nature == CostNature.MATERIAL) DependencyType.MATERIAL else DependencyType.SERVICE,
            order.stageId, stagesById[order.stageId]?.name ?: "Sem etapa", order.name,
            "${order.nature.label} · " + if (order.nature == CostNature.SERVICE) (order.receivedDate?.let { "Concluído em ${it.dateText()}" } ?: "${order.receivedPercent}% concluído · previsão ${order.deliveryExpected.dateOr()}") else order.availabilityText(), purchaseId = order.id)
    }
    val labor = if (activityId == null) {
        val forbidden = schedule.stageSuccessorsOf(stageId) + stageId
        schedule.orderedStages().filterNot { it.id in forbidden }.map { stage ->
            val finish = stage.actualEnd ?: schedule.vertices[stageFinishKey(stage.id)]?.endExclusive?.calendarShift(-1)
            DependencyOption(stageOptionKey(stage.id), DependencyType.LABOR, stage.id, stage.name, stage.name,
                "Etapa inteira · Término → início · Fim ${finish.dateOr()}", previousStageId = stage.id)
        }
    } else {
        val current = ActivityRef(stageId, activityId)
        val forbidden = schedule.successorsOf(current) + current
        schedule.nodes.values.filterNot { it.ref in forbidden }.sortedWith(compareBy(nullsLast()) { schedule.periods[it.ref]?.start }).map { node ->
            val finish = node.activity.actualEnd ?: schedule.periods[node.ref]?.end
            DependencyOption(node.ref.rowKey, DependencyType.LABOR, node.stage.id, node.stage.name, node.activity.name,
                "Atividade · Término → início · Fim ${finish.dateOr()}", previousActivity = node.ref)
        }
    }
    val stageOrder = schedule.orderedStages().mapIndexed { index, stage -> stage.id to index }.toMap()
    return (deliveries + labor).sortedBy { stageOrder[it.stageId] ?: Int.MAX_VALUE }
}

internal data class DeliveryLaborTarget(val stageId: String, val activityId: String? = null) {
    val key get() = activityId?.let { ActivityRef(stageId, it).rowKey } ?: stageOptionKey(stageId)
}

internal fun Project.deliveryLaborTargets(purchaseId: String): List<DeliveryLaborTarget> = stages.flatMap { stage ->
    (if (purchaseId in stage.requiredPurchaseIds) listOf(DeliveryLaborTarget(stage.id)) else emptyList()) +
        stage.activities.filter { purchaseId in it.requiredPurchaseIds }.map { DeliveryLaborTarget(stage.id, it.id) }
}

internal fun Project.deliveryTargetOptions(): List<DependencyOption> {
    val schedule = ActivitySchedule(this)
    return schedule.orderedStages().flatMap { stage ->
        listOf(DependencyOption(stageOptionKey(stage.id), DependencyType.LABOR, stage.id, stage.name, stage.name,
            "Etapa inteira · Todas as atividades aguardam esta entrega", previousStageId = stage.id)) +
            schedule.orderedActivities(stage).map { row ->
                val ref = ActivityRef(stage.id, row.activity.id)
                DependencyOption(ref.rowKey, DependencyType.LABOR, stage.id, stage.name, row.activity.name,
                    "Atividade · Aguarda esta entrega", previousActivity = ref)
            }
    }
}

/** Edit consumers of one delivery atomically without moving the purchase or its payments. */
internal fun Project.linkDeliveryToLabor(purchaseId: String, targets: List<DeliveryLaborTarget>): Project {
    require(purchases.any { it.id == purchaseId }) { "Compra não encontrada." }
    require(targets.distinct().size == targets.size) { "Não repita os vínculos da entrega." }
    val byStage = stages.associateBy { it.id }
    targets.forEach { target ->
        val stage = requireNotNull(byStage[target.stageId]) { "Etapa do vínculo não encontrada." }
        require(target.activityId == null || stage.activities.any { it.id == target.activityId }) { "Atividade do vínculo não encontrada." }
    }
    val selected = targets.toSet()
    fun references(ids: List<String>, target: DeliveryLaborTarget): List<String> = when {
        target !in selected -> ids - purchaseId
        purchaseId in ids -> ids
        else -> ids + purchaseId
    }
    return copy(stages = stages.map { stage -> stage.copy(
        requiredPurchaseIds = references(stage.requiredPurchaseIds, DeliveryLaborTarget(stage.id)),
        activities = stage.activities.map { activity -> activity.copy(
            requiredPurchaseIds = references(activity.requiredPurchaseIds, DeliveryLaborTarget(stage.id, activity.id))) })
    }).also { it.validate() }
}

internal fun Project.recordStartDependencies(stageId: String, activityId: String?, previous: List<String>, deliveries: List<String>): Project {
    val stage = requireNotNull(stages.firstOrNull { it.id == stageId }) { "Etapa não encontrada." }
    val next = if (activityId == null) stage.copy(predecessorStageIds = previous, requiredPurchaseIds = deliveries)
    else {
        val activity = requireNotNull(stage.activities.firstOrNull { it.id == activityId }) { "Atividade não encontrada." }
        val refs = ActivitySchedule(this).nodes.keys.associateBy { it.key }
        val updated = activity.copy(predecessors = previous.map { requireNotNull(refs[it]) { "Atividade anterior não encontrada." } },
            requiredPurchaseIds = deliveries)
        stage.copy(activities = stage.activities.upsert(updated, LaborActivity::id))
    }
    return copy(stages = stages.upsert(next, Stage::id)).also { it.validate() }
}
