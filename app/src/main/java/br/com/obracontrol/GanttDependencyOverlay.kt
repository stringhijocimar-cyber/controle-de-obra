package br.com.obracontrol

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private data class MaterialGanttEdge(val source: String, val target: String, val order: Purchase,
    val start: LocalDate, val targetName: String, val stageId: String)

@Composable
internal fun GanttDependencyOverlay(schedule: ActivitySchedule, axis: GanttAxis, listState: LazyListState,
    leading: Dp, chartWidth: Dp, scroll: ScrollState, critical: CriticalPath? = null) {
    val visible = listState.layoutInfo.visibleItemsInfo.associateBy { it.key }
    val edges = schedule.nodes.values.flatMap { next -> next.activity.predecessors.map { it to next.ref } }
        .filter { (from, to) -> from.rowKey in visible && to.rowKey in visible && (schedule.periods[from] != null || schedule.nodes.getValue(from).activity.actualEnd != null) && schedule.periods[to] != null }
    val stageEdges = schedule.project.stages.flatMap { stage -> stage.predecessorStageIds.map { it to stage.id } }
        .filter { (from, to) -> stageFinishKey(from) in visible && stageFinishKey(to) in visible &&
            schedule.vertices[stageFinishKey(from)]?.endExclusive != null && schedule.stagePeriods[to] != null }
    val materialEdges = buildList {
        schedule.project.stages.forEach { stage ->
            fun link(id: String, target: String, start: LocalDate?, name: String) {
                if (target !in visible || start == null) return
                val order = schedule.project.purchases.firstOrNull { it.id == id } ?: return
                if (order.availabilityDate == null) return
                val source = (listOf(stage.id) + schedule.project.stages.map { it.id }).distinct()
                    .map { deliveryRowKey(it, id) }.firstOrNull { it in visible } ?: return
                add(MaterialGanttEdge(source, target, order, start, name, stage.id))
            }
            stage.requiredPurchaseIds.forEach { link(it, "stage/${stage.id}/execution", schedule.stagePeriods[stage.id]?.start, stage.name) }
            stage.activities.forEach { activity ->
                activity.requiredPurchaseIds.filterNot { it in stage.requiredPurchaseIds }.forEach {
                    link(it, ActivityRef(stage.id, activity.id).rowKey, schedule.period(stage.id, activity.id)?.start, activity.name)
                }
            }
        }
    }
    Canvas(Modifier.fillMaxSize().padding(start = leading).clipToBounds().testTag("gantt-dependencies").semantics {
        contentDescription = "${edges.size} vínculos término/início visíveis. " + edges.joinToString("; ") {
            "${schedule.nodes.getValue(it.first).activity.name} → ${schedule.nodes.getValue(it.second).activity.name}"
        } + ". ${materialEdges.size} vínculos entrega/início visíveis. " + materialEdges.joinToString("; ") { "${it.order.name} → ${it.targetName}" } +
            ". ${stageEdges.size} vínculos entre etapas visíveis. " + stageEdges.joinToString("; ") { (from, to) -> "${schedule.project.stageName(from)} → ${schedule.project.stageName(to)}" }
    }) {
        fun arrow(x1: Float, y1: Float, x2: Float, y2: Float, color: Color, forecast: Boolean = false) {
            val gap = 7.dp.toPx(); val approach = y2 - if (y2 >= y1) gap else -gap
            val path = Path().apply {
                moveTo(x1, y1); lineTo(x1 + gap, y1); lineTo(x1 + gap, approach)
                lineTo(x2 - gap, approach); lineTo(x2 - gap, y2); lineTo(x2, y2)
            }
            drawPath(path, color.copy(alpha = 0.8f), style = Stroke(1.3.dp.toPx(), pathEffect = if (forecast)
                PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null))
            drawLine(color, Offset(x2 - 4.dp.toPx(), y2 - 3.dp.toPx()), Offset(x2, y2), 1.3.dp.toPx())
            drawLine(color, Offset(x2 - 4.dp.toPx(), y2 + 3.dp.toPx()), Offset(x2, y2), 1.3.dp.toPx())
        }
        edges.forEach { (from, to) ->
            val previous = visible.getValue(from.rowKey); val next = visible.getValue(to.rowKey)
            val actualFinish = schedule.nodes.getValue(from).activity.actualEnd
            val finish = actualFinish ?: schedule.periods.getValue(from)!!.end
            val x1 = chartWidth.toPx() * (if (actualFinish != null) axis.dayCenter(finish) else axis.boundary(finish.plusDays(1))) - scroll.value + if (actualFinish != null) 5.dp.toPx() else 0f
            val x2 = chartWidth.toPx() * axis.boundary(schedule.periods.getValue(to)!!.start) - scroll.value
            val y1 = previous.offset + previous.size * if (actualFinish != null) 0.75f else 0.5f
            val y2 = next.offset + next.size / 2f
            arrow(x1, y1, x2, y2, if (critical?.binding(from.rowKey, to.rowKey) == true) CriticalRed else Blue)
        }
        stageEdges.forEach { (from, to) ->
            val previous = visible.getValue(stageFinishKey(from)); val next = visible.getValue(stageFinishKey(to))
            val x1 = chartWidth.toPx() * axis.boundary(schedule.vertices.getValue(stageFinishKey(from)).endExclusive!!) - scroll.value
            val x2 = chartWidth.toPx() * axis.boundary(schedule.stagePeriods.getValue(to)!!.start) - scroll.value
            arrow(x1, previous.offset + previous.size / 2f, x2, next.offset + next.size / 2f,
                if (critical?.binding(stageFinishKey(from), stageReleaseKey(to)) == true) CriticalRed else Blue)
        }
        materialEdges.forEach { edge ->
            val previous = visible.getValue(edge.source); val next = visible.getValue(edge.target)
            val x1 = chartWidth.toPx() * axis.dayCenter(edge.order.availabilityDate!!) - scroll.value + 7.dp.toPx()
            val x2 = chartWidth.toPx() * axis.boundary(edge.start) - scroll.value
            val binding = if (edge.target.startsWith("activity/")) critical?.binding(materialScheduleKey(edge.order.id), edge.target) == true
                else critical?.deliveryCriticalForStage(edge.order.id, edge.stageId) == true
            arrow(x1, previous.offset + previous.size / 2f, x2, next.offset + next.size / 2f,
                if (binding) CriticalRed else if (edge.order.receivedDate != null) Green else MaterialArrival,
                edge.order.receivedDate == null)
        }
    }
}
