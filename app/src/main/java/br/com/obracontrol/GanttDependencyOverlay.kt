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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun GanttDependencyOverlay(schedule: ActivitySchedule, axis: GanttAxis, listState: LazyListState,
    leading: Dp, chartWidth: Dp, scroll: ScrollState) {
    val visible = listState.layoutInfo.visibleItemsInfo.associateBy { it.key }
    val edges = schedule.nodes.values.flatMap { next -> next.activity.predecessors.map { it to next.ref } }
        .filter { (from, to) -> from.rowKey in visible && to.rowKey in visible && (schedule.periods[from] != null || schedule.nodes.getValue(from).activity.actualEnd != null) && schedule.periods[to] != null }
    Canvas(Modifier.fillMaxSize().padding(start = leading).clipToBounds().testTag("gantt-dependencies").semantics {
        contentDescription = "${edges.size} vínculos término/início visíveis. " + edges.joinToString("; ") {
            "${schedule.nodes.getValue(it.first).activity.name} → ${schedule.nodes.getValue(it.second).activity.name}"
        }
    }) {
        edges.forEach { (from, to) ->
            val previous = visible.getValue(from.rowKey); val next = visible.getValue(to.rowKey)
            val actualFinish = schedule.nodes.getValue(from).activity.actualEnd
            val finish = actualFinish ?: schedule.periods.getValue(from)!!.end
            val x1 = chartWidth.toPx() * (if (actualFinish != null) axis.dayCenter(finish) else axis.boundary(finish.plusDays(1))) - scroll.value + if (actualFinish != null) 5.dp.toPx() else 0f
            val x2 = chartWidth.toPx() * axis.boundary(schedule.periods.getValue(to)!!.start) - scroll.value
            val y1 = previous.offset + previous.size * if (actualFinish != null) 0.75f else 0.5f
            val y2 = next.offset + next.size / 2f
            val gap = 7.dp.toPx(); val approach = y2 - if (y2 >= y1) gap else -gap
            val path = Path().apply {
                moveTo(x1, y1); lineTo(x1 + gap, y1); lineTo(x1 + gap, approach)
                lineTo(x2 - gap, approach); lineTo(x2 - gap, y2); lineTo(x2, y2)
            }
            drawPath(path, Blue.copy(alpha = 0.8f), style = Stroke(1.3.dp.toPx()))
            drawLine(Blue, Offset(x2 - 4.dp.toPx(), y2 - 3.dp.toPx()), Offset(x2, y2), 1.3.dp.toPx())
            drawLine(Blue, Offset(x2 - 4.dp.toPx(), y2 + 3.dp.toPx()), Offset(x2, y2), 1.3.dp.toPx())
        }
    }
}
