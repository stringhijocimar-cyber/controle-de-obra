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
internal fun stageFinishKey(id: String) = "stage/$id/general"
internal fun stageReleaseKey(id: String) = "release/$id"
internal fun materialScheduleKey(id: String) = "material/$id"
internal enum class ScheduleKind { STAGE, ACTIVITY, MATERIAL, RELEASE, FINISH }
internal data class ScheduleLink(val from: String, val to: String, val lagDays: Long = 0)
internal data class ScheduleVertex(val key: String, val label: String, val kind: ScheduleKind,
    val stageId: String? = null, val activityRef: ActivityRef? = null, val purchaseId: String? = null,
    val start: LocalDate?, val endExclusive: LocalDate?, val fixed: Boolean = false, val durationKnown: Boolean = true) {
    val durationDays get() = if (start == null || endExclusive == null) 0 else DAYS.between(start, endExclusive)
    val period get() = start?.let { first -> endExclusive?.let { last ->
        if (kind == ScheduleKind.FINISH) GanttPeriod(last.calendarShift(-1), last.calendarShift(-1))
        else GanttPeriod(first, if (last > first) last.calendarShift(-1) else first)
    } }
}
internal fun LocalDate.calendarShift(days: Long): LocalDate = runCatching { plusDays(days) }.getOrElse {
    throw IllegalArgumentException("As datas dos vínculos ultrapassam o calendário permitido.")
}
internal fun Stage.baselinePeriod(): GanttPeriod? = (plannedStart ?: plannedEnd)?.let { GanttPeriod(it, plannedEnd ?: it) }
internal val Stage.hasScheduleConstraints get() = predecessorStageIds.isNotEmpty() || hasRequiredDeliveries || activities.any { it.predecessors.isNotEmpty() }

/** One acyclic network includes stages, activities and delivery milestones. Saved dates stay as the baseline. */
internal class ActivitySchedule(val project: Project) {
    private val purchasesById = project.purchases.associateBy { it.id }
    private val stagesById = project.stages.associateBy { it.id }
    val nodes = project.stages.flatMap { stage -> stage.activities.map { ScheduledActivity(ActivityRef(stage.id, it.id), stage, it) } }.associateBy { it.ref }
    val periods: Map<ActivityRef, GanttPeriod?>
    val stagePeriods: Map<String, GanttPeriod?>
    val links: List<ScheduleLink>
    val vertices: Map<String, ScheduleVertex>
    val topological: List<String>
    private val outgoing: Map<String, List<ScheduleLink>>
    init {
        val origins = project.stages.associate { stage -> stage.id to
            (listOfNotNull(stage.baselinePeriod()?.start) + stage.activities.mapNotNull { it.planned(stage)?.start }).minOrNull() }
        val edges = mutableListOf<ScheduleLink>()
        val keys = linkedSetOf<String>()
        project.stages.forEach { stage ->
            require(stage.predecessorStageIds.size <= 50 && stage.predecessorStageIds.distinct().size == stage.predecessorStageIds.size) { "Use até 50 etapas anteriores, sem repetir." }
            stage.predecessorStageIds.forEach {
                require(it in stagesById && it != stage.id) { "Selecione outra etapa existente como anterior." }
            }
            keys += stageFinishKey(stage.id)
            if (stage.predecessorStageIds.isNotEmpty()) {
                keys += stageReleaseKey(stage.id)
                stage.predecessorStageIds.forEach { edges += ScheduleLink(stageFinishKey(it), stageReleaseKey(stage.id)) }
            }
            project.materialAvailability(stage, byId = purchasesById)
            if (stage.activities.isEmpty()) {
                if (stage.predecessorStageIds.isNotEmpty()) edges += ScheduleLink(stageReleaseKey(stage.id), stageFinishKey(stage.id))
                stage.requiredPurchaseIds.forEach { id -> keys += materialScheduleKey(id); edges += ScheduleLink(materialScheduleKey(id), stageFinishKey(stage.id)) }
            }
            stage.activities.forEach { activity ->
                val ref = ActivityRef(stage.id, activity.id); keys += ref.rowKey
                require(activity.predecessors.size <= 50 && activity.predecessors.distinct().size == activity.predecessors.size) { "Confira os vínculos da atividade; use até 50 anteriores, sem repetir." }
                activity.predecessors.forEach { previous ->
                    require(previous in nodes && previous != ref) { "Selecione outra atividade existente como anterior." }
                    edges += ScheduleLink(previous.rowKey, ref.rowKey)
                }
                if (stage.predecessorStageIds.isNotEmpty()) {
                    val offset = activity.planned(stage)?.start?.let { start -> origins[stage.id]?.let { DAYS.between(it, start) } } ?: 0
                    edges += ScheduleLink(stageReleaseKey(stage.id), ref.rowKey, offset)
                }
                project.materialAvailability(stage, activity, purchasesById).purchases.forEach { order ->
                    keys += materialScheduleKey(order.id); edges += ScheduleLink(materialScheduleKey(order.id), ref.rowKey)
                }
                edges += ScheduleLink(ref.rowKey, stageFinishKey(stage.id))
            }
        }
        links = edges.distinct()
        outgoing = links.groupBy { it.from }
        val incoming = links.groupBy { it.to }
        val remaining = keys.associateWith { incoming[it].orEmpty().size }.toMutableMap()
        val queue = ArrayDeque(keys.filter { remaining.getValue(it) == 0 })
        val calculated = linkedMapOf<String, ScheduleVertex>()
        val activityPeriods = linkedMapOf<ActivityRef, GanttPeriod?>()
        val stageForecasts = linkedMapOf<String, GanttPeriod?>()
        val activityByKey = nodes.values.associateBy { it.ref.rowKey }
        val stageByFinish = project.stages.associateBy { stageFinishKey(it.id) }
        val stageByRelease = project.stages.filter { it.predecessorStageIds.isNotEmpty() }.associateBy { stageReleaseKey(it.id) }
        val materialByKey = purchasesById.values.associateBy { materialScheduleKey(it.id) }
        fun workVertex(key: String, label: String, kind: ScheduleKind, stage: Stage, activity: LaborActivity?, forecast: GanttPeriod?): ScheduleVertex {
            val actualEnd = activity?.actualEnd ?: if (activity == null) stage.actualEnd else null
            val actualStart = activity?.actualStart ?: if (activity == null) stage.actualStart else null
            val first = if (actualEnd != null) actualStart ?: minOf(forecast?.start ?: actualEnd, actualEnd) else forecast?.start
            val end = (actualEnd ?: forecast?.end)?.calendarShift(1)
            return ScheduleVertex(key, label, kind, stage.id, activity?.let { ActivityRef(stage.id, it.id) }, start = first, endExclusive = end,
                fixed = (activity?.progress ?: stage.laborProgress) == 100,
                durationKnown = (activity?.planned(stage) ?: stage.baselinePeriod()) != null || (actualStart != null && actualEnd != null))
        }
        while (queue.isNotEmpty()) {
            val key = queue.removeFirst()
            val constraints = incoming[key].orEmpty().map { edge -> calculated.getValue(edge.from).endExclusive?.calendarShift(edge.lagDays) }
            val unknown = constraints.any { it == null }
            val earliest = constraints.filterNotNull().maxOrNull()
            val activityNode = activityByKey[key]
            val releasedStage = stageByRelease[key]
            val stage = stageByFinish[key]
            val vertex = when {
                activityNode != null -> {
                    val s = activityNode.stage; val activity = activityNode.activity
                    val baseline = activity.planned(s)
                    val forecast = if (unknown) null else constrainedPeriod(baseline, earliest)
                    activityPeriods[activityNode.ref] = forecast
                    workVertex(key, activityNode.label, ScheduleKind.ACTIVITY, s, activity, forecast)
                }
                releasedStage != null -> {
                    val first = if (unknown) null else listOfNotNull(origins[releasedStage.id], earliest).maxOrNull()
                    ScheduleVertex(key, releasedStage.name, ScheduleKind.RELEASE, releasedStage.id, start = first, endExclusive = first)
                }
                stage != null -> {
                    if (stage.activities.isEmpty()) {
                        val forecast = if (unknown) null else constrainedPeriod(stage.baselinePeriod(), earliest)
                        stageForecasts[stage.id] = forecast
                        workVertex(key, stage.name, ScheduleKind.STAGE, stage, null, forecast)
                    } else {
                        val children = stage.activities.map { calculated.getValue(ActivityRef(stage.id, it.id).rowKey).period }
                        val baseline = stage.baselinePeriod().takeIf { !stage.hasScheduleConstraints }
                        val known = children.filterNotNull() + listOfNotNull(baseline)
                        val forecast = if (unknown || known.isEmpty()) null else GanttPeriod(known.minOf { it.start }, known.maxOf { it.end })
                        stageForecasts[stage.id] = forecast
                        val actualEnd = stage.actualEnd ?: stage.activities.takeIf { it.all { a -> a.progress == 100 && a.actualEnd != null } }?.maxOf { it.actualEnd!! }
                        val end = (actualEnd ?: forecast?.end)?.calendarShift(1)
                        ScheduleVertex(key, stage.name, ScheduleKind.FINISH, stage.id, start = end, endExclusive = end, fixed = stage.laborProgress == 100)
                    }
                }
                else -> {
                    val order = materialByKey.getValue(key)
                    ScheduleVertex(key, order.name, ScheduleKind.MATERIAL, purchaseId = order.id, start = order.availabilityDate,
                        endExclusive = order.availabilityDate, fixed = order.receivedDate != null)
                }
            }
            calculated[key] = vertex
            outgoing[key].orEmpty().forEach { edge ->
                remaining[edge.to] = remaining.getValue(edge.to) - 1
                if (remaining.getValue(edge.to) == 0) queue.add(edge.to)
            }
        }
        require(calculated.size == keys.size) { "Os vínculos formam um ciclo entre etapas ou atividades. Remova o vínculo com uma sucessora." }
        vertices = calculated; topological = calculated.keys.toList(); periods = activityPeriods; stagePeriods = stageForecasts
    }
    fun period(stageId: String, activityId: String) = periods[ActivityRef(stageId, activityId)]
    fun previousText(activity: LaborActivity): String = activity.predecessors.joinToString("; ") { nodes.getValue(it).label }
    fun stagePreviousText(stage: Stage) = stage.predecessorStageIds.joinToString("; ") { stagesById.getValue(it).name }
    fun dependencyText(stage: Stage, activity: LaborActivity): String = listOf(previousText(activity),
        stagePreviousText(stage).takeIf(String::isNotBlank)?.let { "Etapa anterior: $it" }.orEmpty(),
        project.materialAvailability(stage, activity, purchasesById).purchases.joinToString("; ") { "Entrega: ${it.name}" })
        .filter(String::isNotBlank).joinToString("; ")
    private fun reachable(starts: List<String>): Set<String> {
        val found = mutableSetOf<String>(); val queue = ArrayDeque(starts)
        while (queue.isNotEmpty()) outgoing[queue.removeFirst()].orEmpty().forEach { if (found.add(it.to)) queue.add(it.to) }
        return found
    }
    fun successorsOf(ref: ActivityRef): Set<ActivityRef> = reachable(listOf(ref.rowKey)).mapNotNull { vertices[it]?.activityRef }.toSet()
    fun stageSuccessorsOf(id: String): Set<String> = reachable(listOf(stageFinishKey(id)) + project.stages.firstOrNull { it.id == id }?.activities.orEmpty().map { ActivityRef(id, it.id).rowKey })
        .mapNotNull { key -> vertices[key]?.takeIf { it.kind == ScheduleKind.STAGE || it.kind == ScheduleKind.FINISH }?.stageId }.filterNot { it == id }.toSet()
    fun orderedStages(): List<Stage> = project.stages.sortedWith(compareBy(nullsLast()) { stagePeriods[it.id]?.start ?: it.actualStart ?: it.actualEnd })
    fun orderedActivities(stage: Stage): List<LaborAllocationRow> = stage.laborAllocation().rows.sortedWith(compareBy(nullsLast()) {
        period(stage.id, it.activity.id)?.start ?: it.activity.actualStart ?: it.activity.actualEnd })
}

internal fun Project.withoutDanglingActivityLinks(): Project {
    val refs = stages.flatMap { stage -> stage.activities.map { ActivityRef(stage.id, it.id) } }.toSet()
    val purchaseIds = purchases.map { it.id }.toSet(); val stageIds = stages.map { it.id }.toSet()
    return copy(stages = stages.map { stage -> stage.copy(predecessorStageIds = stage.predecessorStageIds.filter { it in stageIds },
        requiredPurchaseIds = stage.requiredPurchaseIds.filter { it in purchaseIds }, activities = stage.activities.map { activity ->
        activity.copy(predecessors = activity.predecessors.filter { it in refs }, requiredPurchaseIds = activity.requiredPurchaseIds.filter { it in purchaseIds })
    }) })
}
