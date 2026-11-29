package br.com.obracontrol

import java.util.ArrayDeque

internal data class ActivityRef(val stageId: String, val activityId: String) {
    val key get() = "${stageId.length}:$stageId$activityId"
    val rowKey get() = "activity/$key"
}
internal data class ScheduledActivity(val ref: ActivityRef, val stage: Stage, val activity: LaborActivity) {
    val label get() = "${stage.name} / ${activity.name}"
}

/** Every edge is finish-to-start. Raw dates remain the user's baseline. */
internal class ActivitySchedule(val project: Project) {
    private val purchasesById = project.purchases.associateBy { it.id }
    val nodes = project.stages.flatMap { stage -> stage.activities.map { ScheduledActivity(ActivityRef(stage.id, it.id), stage, it) } }
        .associateBy { it.ref }
    val periods: Map<ActivityRef, GanttPeriod?>
    val stagePeriods: Map<String, GanttPeriod?>
    init {
        project.stages.forEach { project.materialAvailability(it, byId = purchasesById) }
        val successors = nodes.keys.associateWith { mutableListOf<ActivityRef>() }
        val remaining = nodes.mapValues { (_, node) ->
            val refs = node.activity.predecessors
            require(refs.size <= 50 && refs.distinct().size == refs.size) { "Confira os vínculos da atividade; use até 50 anteriores, sem repetir." }
            refs.forEach { ref ->
                require(ref in nodes) { "Uma atividade anterior vinculada não existe mais." }
                require(ref != node.ref) { "Uma atividade não pode depender dela mesma." }
                successors.getValue(ref) += node.ref
            }
            refs.size
        }.toMutableMap()
        val queue = ArrayDeque(remaining.filterValues { it == 0 }.keys)
        val result = linkedMapOf<ActivityRef, GanttPeriod?>()
        while (queue.isNotEmpty()) {
            val ref = queue.removeFirst(); val node = nodes.getValue(ref)
            val baseline = node.activity.planned(node.stage)
            val materials = project.materialAvailability(node.stage, node.activity, purchasesById)
            val dates = node.activity.predecessors.map { previous -> nodes.getValue(previous).activity.actualEnd ?: result[previous]?.end }
            result[ref] = if (dates.any { it == null } || (materials.purchases.isNotEmpty() && materials.date == null)) null
                else constrainedPeriod(baseline, listOfNotNull(materials.date, dates.filterNotNull().maxOrNull()?.let {
                    runCatching { it.plusDays(1) }.getOrElse { throw IllegalArgumentException("As datas dos vínculos ultrapassam o calendário permitido.") }
                }).maxOrNull())
            successors.getValue(ref).forEach { next ->
                remaining[next] = remaining.getValue(next) - 1
                if (remaining.getValue(next) == 0) queue.add(next)
            }
        }
        require(result.size == nodes.size) { "Os vínculos formam um ciclo. Uma atividade não pode depender de uma sucessora." }
        periods = result
        stagePeriods = project.stages.associate { stage ->
            val baseline = stage.plannedStart?.let { start -> stage.plannedEnd?.let { GanttPeriod(start, it) } }
            val materials = project.materialAvailability(stage, byId = purchasesById)
            val children = stage.activities.map { periods[ActivityRef(stage.id, it.id)] }
            val period = when {
                !stage.hasRequiredDeliveries -> baseline
                materials.purchases.isNotEmpty() && materials.date == null -> null
                children.any { it == null } -> null
                children.isNotEmpty() -> GanttPeriod(children.filterNotNull().minOf { it.start }, children.filterNotNull().maxOf { it.end })
                else -> constrainedPeriod(baseline ?: (stage.plannedStart ?: stage.plannedEnd)?.let { GanttPeriod(it, it) }, materials.date)
            }
            stage.id to period
        }
    }
    fun period(stageId: String, activityId: String) = periods[ActivityRef(stageId, activityId)]
    fun previousText(activity: LaborActivity): String = activity.predecessors.joinToString("; ") { nodes.getValue(it).label }
    fun dependencyText(stage: Stage, activity: LaborActivity): String = listOf(previousText(activity),
        project.materialAvailability(stage, activity, purchasesById).purchases.joinToString("; ") { "Entrega: ${it.name}" })
        .filter(String::isNotBlank).joinToString("; ")
    fun successorsOf(ref: ActivityRef): Set<ActivityRef> {
        val found = mutableSetOf<ActivityRef>(); val queue = ArrayDeque<ActivityRef>(); queue.add(ref)
        val outgoing = nodes.values.flatMap { node -> node.activity.predecessors.map { it to node.ref } }.groupBy({ it.first }, { it.second })
        while (queue.isNotEmpty()) outgoing[queue.removeFirst()].orEmpty().forEach { if (found.add(it)) queue.add(it) }
        return found
    }
}

internal fun Project.withoutDanglingActivityLinks(): Project {
    val refs = stages.flatMap { stage -> stage.activities.map { ActivityRef(stage.id, it.id) } }.toSet()
    val purchaseIds = purchases.map { it.id }.toSet()
    return copy(stages = stages.map { stage -> stage.copy(requiredPurchaseIds = stage.requiredPurchaseIds.filter { it in purchaseIds }, activities = stage.activities.map { activity ->
        activity.copy(predecessors = activity.predecessors.filter { it in refs }, requiredPurchaseIds = activity.requiredPurchaseIds.filter { it in purchaseIds })
    }) })
}
