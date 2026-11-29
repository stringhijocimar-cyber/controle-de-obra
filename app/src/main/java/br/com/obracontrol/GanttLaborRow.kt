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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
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
internal fun GanttLaborRow(stage: Stage, row: LaborAllocationRow, timeline: GanttTimeline, today: LocalDate,
    labelWidth: Dp, chartWidth: Dp, scroll: ScrollState, infoScroll: ScrollState, period: GanttPeriod?, previous: String, critical: Boolean = false, edit: () -> Unit) {
    val activity = row.activity
    val height = 40.dp * maxOf(1f, LocalDensity.current.fontScale)
    Row(Modifier.fillMaxWidth().height(height).background(LaborRowTint), verticalAlignment = Alignment.CenterVertically) {
        GanttItemCells(activity.name, listOf(row.amount.costText(), "${activity.progress}%", period?.start.ganttShortDate(),
            period?.end.ganttShortDate(), previous.ifBlank { "—" }), labelWidth, infoScroll, Green,
            description = "${activity.name} · ${row.amount.costText()} · ${if (row.automatic) "Rateado" else "Informado"} · ${period?.dates() ?: UNDEFINED} · Anteriores: ${previous.ifBlank { "Nenhuma" }}", open = edit)
        Box(Modifier.weight(1f).horizontalScroll(scroll)) {
            Canvas(Modifier.size(chartWidth, height).testTag("gantt-activity-${stage.id}-${activity.id}")
                .clickable(onClickLabel = "Editar ${activity.name}", onClick = edit).semantics {
                    contentDescription = "${activity.name} · ${row.amount.costText()} · ${activity.progress}% · Previsto ${period?.dates() ?: UNDEFINED} · Real ${activity.actual?.dates() ?: UNDEFINED}" + if (critical) " · Caminho crítico · Folga zero" else ""
                }) {
                timeline.gridDates(chartWidth.value).forEach { date ->
                    val x = size.width * timeline.axis.boundary(date)
                    drawLine(Line, Offset(x, 0f), Offset(x, size.height), 0.8.dp.toPx())
                }
                period?.let {
                    val left = size.width * timeline.axis.boundary(it.start)
                    val right = size.width * timeline.axis.boundary(it.end.plusDays(1))
                    val width = (right - left).coerceAtLeast(1.dp.toPx())
                    val top = (size.height - 10.dp.toPx()) / 2f
                    if (critical) drawRoundRect(CriticalRed, Offset(left - 1.dp.toPx(), top - 2.dp.toPx()), Size(width + 2.dp.toPx(), 14.dp.toPx()), CornerRadius(3.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    drawRoundRect(Green.copy(alpha = 0.18f), Offset(left, top), Size(width, 10.dp.toPx()), CornerRadius(3.dp.toPx()))
                    if (activity.progress > 0) drawRoundRect(Green, Offset(left, top), Size(width * activity.progress / 100f, 10.dp.toPx()), CornerRadius(3.dp.toPx()))
                }
                activity.actualEnd?.let {
                    val x = size.width * timeline.axis.dayCenter(it)
                    drawCircle(Green, 5.dp.toPx(), Offset(x, size.height * 0.75f))
                }
                if (today in timeline.axis.start..timeline.axis.end) {
                    val x = size.width * timeline.axis.dayCenter(today)
                    drawLine(Muted, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                }
            }
        }
    }
}
