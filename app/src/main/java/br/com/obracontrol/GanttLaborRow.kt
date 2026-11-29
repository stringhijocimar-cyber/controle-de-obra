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
    labelWidth: Dp, chartWidth: Dp, scroll: ScrollState, edit: () -> Unit) {
    val activity = row.activity
    val height = 92.dp * maxOf(1f, LocalDensity.current.fontScale)
    val period = activity.planned(stage)
    Row(Modifier.fillMaxWidth().height(height).background(LaborRowTint), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(labelWidth).clickable(onClickLabel = "Editar atividade", onClick = edit)
            .padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(activity.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(row.amount.costText(), color = Green, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text("${if (row.automatic) "Rateado" else if (activity.cost != null) "Informado" else "Sem valor"} · ${activity.progress}%", color = Muted, style = MaterialTheme.typography.labelSmall)
            Text(period?.dates() ?: "Prazo a definir", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.weight(1f).horizontalScroll(scroll)) {
            Canvas(Modifier.size(chartWidth, height).testTag("gantt-activity-${stage.id}-${activity.id}")
                .clickable(onClickLabel = "Editar ${activity.name}", onClick = edit).semantics {
                    contentDescription = "${activity.name} · ${row.amount.costText()} · ${activity.progress}% · Previsto ${period?.dates() ?: UNDEFINED} · Real ${activity.actual?.dates() ?: UNDEFINED}"
                }) {
                timeline.gridDates(chartWidth.value).forEach { date ->
                    val x = size.width * timeline.axis.boundary(date)
                    drawLine(Line, Offset(x, 0f), Offset(x, size.height), 0.8.dp.toPx())
                }
                period?.let {
                    val left = size.width * timeline.axis.boundary(it.start)
                    val right = size.width * timeline.axis.boundary(it.end.plusDays(1))
                    val width = (right - left).coerceAtLeast(1.dp.toPx())
                    val top = size.height * 0.4f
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
