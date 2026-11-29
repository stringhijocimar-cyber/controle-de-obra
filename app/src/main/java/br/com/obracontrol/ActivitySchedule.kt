package br.com.obracontrol

import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS
import java.util.ArrayDeque

internal data class ActivityRef(val stageId: String, val activityId: String) {
    val key get() = "${stageId.length}:$stageId$activityId"
    val rowKey get() = "activity/$key"
}
internal data class ScheduledActivity(val ref: ActivityRef, val stage: Stage, val activity: LaborActivity) {
    val label get() = "${stage.name} / ${activity.name}"
}

/** Every edge is finish-to-start. Raw dates remain the user's baseline. */
internal class ActivitySchedule(project: Project) {
    val nodes = project.stages.flatMap { stage -> stage.activities.map { ScheduledActivity(ActivityRef(stage.id, it.id), stage, it) } }
        .associateBy { it.ref }
    val periods: Map<ActivityRef, GanttPeriod?>
    init {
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
            val dates = node.activity.predecessors.map { previous -> nodes.getValue(previous).activity.actualEnd ?: result[previous]?.end }
            result[ref] = if (dates.any { it == null }) null else if (dates.isEmpty()) baseline else {
                runCatching {
                    val earliest = dates.filterNotNull().max().plusDays(1)
                    val start = maxOf(baseline?.start ?: earliest, earliest)
                    GanttPeriod(start, start.plusDays(baseline?.let { DAYS.between(it.start, it.end) } ?: 0))
                }.getOrElse { throw IllegalArgumentException("As datas dos vínculos ultrapassam o calendário permitido.") }
            }
            successors.getValue(ref).forEach { next ->
                remaining[next] = remaining.getValue(next) - 1
                if (remaining.getValue(next) == 0) queue.add(next)
            }
        }
        require(result.size == nodes.size) { "Os vínculos formam um ciclo. Uma atividade não pode depender de uma sucessora." }
        periods = result
    }
    fun period(stageId: String, activityId: String) = periods[ActivityRef(stageId, activityId)]
    fun previousText(activity: LaborActivity): String = activity.predecessors.joinToString("; ") { nodes.getValue(it).label }
    fun successorsOf(ref: ActivityRef): Set<ActivityRef> {
        val found = mutableSetOf<ActivityRef>(); val queue = ArrayDeque<ActivityRef>(); queue.add(ref)
        val outgoing = nodes.values.flatMap { node -> node.activity.predecessors.map { it to node.ref } }.groupBy({ it.first }, { it.second })
        while (queue.isNotEmpty()) outgoing[queue.removeFirst()].orEmpty().forEach { if (found.add(it)) queue.add(it) }
        return found
    }
}

internal fun Project.withoutDanglingActivityLinks(): Project {
    val refs = stages.flatMap { stage -> stage.activities.map { ActivityRef(stage.id, it.id) } }.toSet()
    return copy(stages = stages.map { stage -> stage.copy(activities = stage.activities.map { activity ->
        activity.copy(predecessors = activity.predecessors.filter { it in refs })
    }) })
}
