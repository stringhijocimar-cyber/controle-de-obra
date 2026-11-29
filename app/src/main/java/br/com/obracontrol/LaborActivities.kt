package br.com.obracontrol

import java.time.LocalDate
import kotlin.math.roundToInt

internal data class LaborActivity(
    val id: String = newId(), val name: String = "", val cost: Long? = null,
    val progress: Int = 0, val plannedStart: LocalDate? = null, val plannedEnd: LocalDate? = null,
    val actualStart: LocalDate? = null, val actualEnd: LocalDate? = null, val notes: String = "",
    val predecessors: List<ActivityRef> = emptyList(),
    val requiredPurchaseIds: List<String> = emptyList(),
) {
    fun validate() {
        require(name.isNotBlank()) { "Informe o nome da atividade." }
        cost?.let(::checkedMoney)
        require(progress in 0..100) { "O avanço da atividade deve ficar entre 0 e 100%." }
        require(plannedStart == null || plannedEnd == null || plannedEnd >= plannedStart) { "Confira as datas previstas da atividade." }
        require(actualStart == null || actualEnd == null || actualEnd >= actualStart) { "Confira as datas reais da atividade." }
        require(actualEnd == null || progress == 100) { "Para informar o fim real, conclua a atividade em 100%." }
    }
    fun planned(stage: Stage): GanttPeriod? = if (plannedStart == null && plannedEnd == null) {
        activityPeriod(stage.plannedStart, stage.plannedEnd)
    } else activityPeriod(plannedStart, plannedEnd)
    val actual get() = activityPeriod(actualStart, actualEnd)
}

private fun activityPeriod(start: LocalDate?, end: LocalDate?): GanttPeriod? =
    (start ?: end)?.let { GanttPeriod(it, end ?: it) }

internal data class LaborAllocationRow(val activity: LaborActivity, val amount: Long?, val automatic: Boolean)
internal data class LaborAllocation(val rows: List<LaborAllocationRow>, val declared: Long, val undistributed: Long?, val excess: Long) {
    val knownTotal get() = rows.sumOf { it.amount ?: 0 }
    val partial get() = rows.any { it.amount == null }
}

/** Derived shares stay derived: changing the stage value or adding a task redistributes every blank value. */
internal fun Stage.laborAllocation(): LaborAllocation {
    val declared = activities.sumOf { it.cost ?: 0 }
    val blank = activities.count { it.cost == null }
    val rest = budget?.let { (it - declared).coerceAtLeast(0) }
    val share = if (blank > 0) rest?.div(blank) else null
    val remainder: Long = if (blank > 0) rest?.rem(blank) ?: 0L else 0L
    var index = 0
    val rows = activities.map { activity ->
        val amount = activity.cost ?: share?.let { it + if (index++ < remainder) 1L else 0L }
        LaborAllocationRow(activity, amount, activity.cost == null && budget != null)
    }
    return LaborAllocation(rows, declared, if (blank == 0) rest else rest?.let { 0L },
        budget?.let { (declared - it).coerceAtLeast(0) } ?: 0L)
}

internal val Stage.laborProgress: Int get() {
    if (activities.isEmpty()) return progress
    if (activities.all { it.progress == 100 }) return 100
    val rows = laborAllocation().rows
    val total = rows.sumOf { it.amount ?: 0 }
    val weighted = if (rows.all { it.amount != null } && total > 0) {
        rows.sumOf { it.amount!!.toDouble() * it.activity.progress } / total
    } else activities.map { it.progress }.average()
    return weighted.roundToInt().coerceIn(0, 99)
}

internal fun Project.recordLaborActivity(stageId: String, activity: LaborActivity): Project {
    return recordLaborActivities(stageId, listOf(activity))
}

internal fun Project.recordLaborActivities(stageId: String, incoming: List<LaborActivity>): Project {
    require(incoming.isNotEmpty() && incoming.size <= 50) { "Informe de 1 a 50 atividades por vez." }
    requireDistinctIds(incoming.map { it.id })
    incoming.forEach(LaborActivity::validate)
    val stage = requireNotNull(stages.firstOrNull { it.id == stageId }) { "Etapa não encontrada." }
    val activities = incoming.fold(stage.activities) { rows, activity -> rows.upsert(activity, LaborActivity::id) }
    val next = stage.copy(activities = activities).synchronizedLabor()
    return copy(stages = stages.upsert(next, Stage::id)).also { it.validate() }
}

internal fun Project.removeLaborActivity(stageId: String, activityId: String): Project {
    val stage = requireNotNull(stages.firstOrNull { it.id == stageId }) { "Etapa não encontrada." }
    val next = stage.copy(activities = stage.activities.filterNot { it.id == activityId }).synchronizedLabor()
    return copy(stages = stages.upsert(next, Stage::id)).withoutDanglingActivityLinks().also { it.validate() }
}

internal fun Stage.synchronizedLabor(): Stage {
    val value = laborProgress
    return copy(progress = value, actualEnd = actualEnd.takeIf { value == 100 })
}
