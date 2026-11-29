package br.com.obracontrol

import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS

/** CPM backward pass over the same forward schedule. Dates are exclusive at work finishes; deliveries have zero duration. */
internal class CriticalPath(val schedule: ActivitySchedule) {
    private val vertices = schedule.vertices
    private val unfinished = vertices.values.filter { !it.fixed && it.kind in setOf(ScheduleKind.ACTIVITY, ScheduleKind.STAGE, ScheduleKind.MATERIAL) }
    val unresolved = unfinished.filter { it.start == null || it.endExclusive == null || !it.durationKnown }
    val complete = unresolved.isEmpty()
    private val projectEnd = schedule.project.stages.mapNotNull { vertices[stageFinishKey(it.id)]?.endExclusive }.maxOrNull()
    val finish: LocalDate? = projectEnd?.calendarShift(-1)
    val slackDays: Map<String, Long?>
    val criticalKeys: Set<String>
    val criticalStages: Set<String>
    val criticalActivities: Set<ActivityRef>
    val criticalMaterials: Set<String>
    val items: List<ScheduleVertex>
    init {
        val outgoing = schedule.links.groupBy { it.from }
        val latestStart = mutableMapOf<String, LocalDate?>()
        val floats = linkedMapOf<String, Long?>()
        schedule.topological.asReversed().forEach { key ->
            val node = vertices.getValue(key)
            if (node.fixed || node.start == null || node.endExclusive == null || projectEnd == null) {
                latestStart[key] = null; floats[key] = null
            } else {
                val downstream = outgoing[key].orEmpty().filter { !vertices.getValue(it.to).fixed }.mapNotNull { edge -> latestStart[edge.to]?.calendarShift(-edge.lagDays) }
                val lastFinish = (downstream + projectEnd).min()
                val first = lastFinish.calendarShift(-node.durationDays)
                latestStart[key] = first
                floats[key] = DAYS.between(node.start, first).takeIf { it >= 0 }
            }
        }
        slackDays = floats
        criticalKeys = floats.filterValues { it == 0L }.keys
        criticalActivities = criticalKeys.mapNotNull { vertices[it]?.activityRef }.toSet()
        criticalMaterials = criticalKeys.mapNotNull { vertices[it]?.purchaseId }.toSet()
        criticalStages = criticalKeys.mapNotNull { vertices[it]?.stageId }.toSet()
        items = vertices.values.filter { node -> node.key in criticalKeys && when (node.kind) {
            ScheduleKind.RELEASE -> false
            ScheduleKind.FINISH -> criticalActivities.none { it.stageId == node.stageId }
            else -> true
        } }.sortedWith(compareBy(nullsLast()) { it.period?.start })
    }
    val summary: String get() = when {
        schedule.project.stages.isEmpty() -> "Cadastre etapas e prazos para calcular o caminho crítico."
        finish == null -> "Caminho crítico a definir · faltam datas"
        schedule.project.stages.all { it.laborProgress == 100 } -> "Execução concluída · fim ${finish.dateText()}"
        !complete -> "Caminho crítico parcial · fim calculado ${finish.dateText()} · ${unresolved.size} item(ns) a definir"
        else -> "Caminho crítico · fim ${finish.dateText()} · ${items.size} item(ns) sem folga"
    }
    fun binding(from: String, to: String): Boolean = schedule.links.any { edge ->
        edge.from == from && edge.to == to && from in criticalKeys && to in criticalKeys &&
            vertices[from]?.endExclusive?.calendarShift(edge.lagDays) == vertices[to]?.start
    }
    fun activitySlack(stageId: String, activityId: String) = slackDays[ActivityRef(stageId, activityId).rowKey]
    fun deliveryCriticalForStage(purchaseId: String, stageId: String): Boolean {
        val stage = schedule.project.stages.firstOrNull { it.id == stageId } ?: return false
        val targets = if (stage.activities.isEmpty()) listOf(stageFinishKey(stageId)) else stage.activities.map { ActivityRef(stageId, it.id).rowKey }
        return targets.any { binding(materialScheduleKey(purchaseId), it) }
    }
}
