package br.com.obracontrol

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun GanttDeliveryRow(order: Purchase, timeline: GanttTimeline, today: LocalDate,
    labelWidth: Dp, chartWidth: Dp, scroll: ScrollState, open: () -> Unit) {
    val height = 88.dp * maxOf(1f, LocalDensity.current.fontScale)
    Row(Modifier.fillMaxWidth().height(height).background(if (order.nature == CostNature.MATERIAL) MaterialRowTint else ServiceRowTint), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(labelWidth).clickable(onClickLabel = "Editar entrega", onClick = open)
            .padding(start = 14.dp, end = 8.dp).testTag("gantt-delivery-name-${order.id}"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(order.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${order.nature.label} · ${stagePercent(order.receivedPercent.toDouble())}",
                style = MaterialTheme.typography.labelSmall, color = MaterialArrival, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Prev.: ${order.deliveryExpected.dateOr()}", style = MaterialTheme.typography.labelSmall, color = Muted)
            if (order.receivedDate != null) Text("Real: ${order.receivedDate.dateText()}", style = MaterialTheme.typography.labelSmall, color = Green)
        }
        Box(Modifier.weight(1f).horizontalScroll(scroll)) {
            Canvas(Modifier.size(chartWidth, height).testTag("gantt-delivery-${order.id}")
                .clickable(onClickLabel = "Editar entrega de ${order.name}", onClick = open).semantics {
                    contentDescription = "${order.name} · Previsão ${order.deliveryExpected.dateOr()} · Recebimento ${order.receivedDate.dateOr()} · ${order.receivedPercent}%"
                }) {
                timeline.gridDates(chartWidth.value).forEach { date ->
                    val x = size.width * timeline.axis.boundary(date)
                    drawLine(Line, Offset(x, 0f), Offset(x, size.height), 0.8.dp.toPx())
                }
                if (today in timeline.axis.start..timeline.axis.end) {
                    val x = size.width * timeline.axis.dayCenter(today)
                    drawLine(Muted, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                }
                val y = size.height / 2
                val expected = order.deliveryExpected?.let { size.width * timeline.axis.dayCenter(it) }
                val received = order.receivedDate?.let { size.width * timeline.axis.dayCenter(it) }
                if (expected != null && received != null) drawLine(MaterialArrival.copy(alpha = 0.35f), Offset(expected, y), Offset(received, y), 3.dp.toPx())
                fun diamond(x: Float, real: Boolean) {
                    val r = 7.dp.toPx()
                    val path = Path().apply { moveTo(x, y - r); lineTo(x + r, y); lineTo(x, y + r); lineTo(x - r, y); close() }
                    if (real) drawPath(path, Green) else {
                        drawPath(path, Color.White)
                        drawPath(path, MaterialArrival, style = Stroke(2.dp.toPx()))
                    }
                }
                expected?.let { diamond(it, false) }
                received?.let { diamond(it, true) }
            }
        }
    }
}
