package br.com.obracontrol

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal data class GanttColumns(val name: Dp, val status: Dp, val duration: Dp, val progress: Dp) {
    val wide get() = status > 0.dp
    val leading get() = name + status + duration + progress
}

@Composable
internal fun ganttColumns(available: Dp): GanttColumns {
    val fontScale = maxOf(1f, LocalDensity.current.fontScale)
    val wide = available >= 640.dp * fontScale
    return if (wide) GanttColumns((available * 0.21f).coerceIn(150.dp, 190.dp), 96.dp * fontScale, 54.dp * fontScale, 88.dp)
    else GanttColumns((available * 0.34f).coerceIn(100.dp, 144.dp), 0.dp, 0.dp, 82.dp)
}

@Composable
internal fun GanttColumnHeader(columns: GanttColumns) {
    Row(Modifier.width(columns.leading).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        GanttHeaderCell("Etapa", columns.name)
        if (columns.wide) {
            GanttHeaderCell("Situação", columns.status, "gantt-status-header")
            GanttHeaderCell("Prazo", columns.duration, "gantt-duration-header")
        }
        GanttHeaderCell("Avanço", columns.progress, "gantt-progress-header")
    }
}

@Composable
private fun GanttHeaderCell(label: String, width: Dp, tag: String = "gantt-name-header") {
    Text(label, Modifier.width(width).padding(horizontal = 6.dp).testTag(tag), color = Color.White,
        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 2)
}

@Composable
internal fun GanttStageLaneCells(row: GanttRow, progress: StageProgress, columns: GanttColumns, height: Dp,
    part: GanttPart, overdue: Boolean, edit: () -> Unit, toggle: () -> Unit, expanded: Boolean, critical: Boolean = false) {
    val stage = row.stage
    val status = if (overdue) "Atrasada" else if (row.totalPeriod == null || (stage.hasScheduleConstraints && row.planned == null && stage.laborProgress < 100)) "Datas a definir" else stage.status
    val duration = if (row.totalPeriod == null) "A definir" else "${row.totalDays} d"
    val value = when (part) { GanttPart.TOTAL -> progress.generalText; GanttPart.LABOR -> "${progress.execution}%"; GanttPart.INPUTS -> progress.materials?.let(::stagePercent) ?: "—" }
    val color = when (part) { GanttPart.TOTAL -> Color.Black; GanttPart.LABOR -> Green; GanttPart.INPUTS -> MaterialArrival }
    val action = if (part == GanttPart.TOTAL) Modifier else Modifier.clickable(role = Role.Button,
        onClickLabel = "Abrir ou fechar ${part.label}", onClick = toggle)
        .testTag(if (part == GanttPart.LABOR) "gantt-labor-toggle-${stage.id}" else "gantt-materials-toggle-${stage.id}")
        .semantics { stateDescription = if (expanded) "Lista aberta" else "Lista fechada" }
    Row(Modifier.width(columns.leading).height(height).then(action), verticalAlignment = Alignment.CenterVertically) {
        if (part == GanttPart.TOTAL) {
            Column(Modifier.width(columns.name).padding(horizontal = 6.dp)
                .clickable(role = Role.Button, onClickLabel = "Editar etapa", onClick = edit).testTag("gantt-edit-${stage.id}")) {
                Text(stage.name, color = if (critical) CriticalRed else Navy, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                    maxLines = if (LocalDensity.current.fontScale > 1.3f) 2 else 1, overflow = TextOverflow.Ellipsis)
                if (!columns.wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(status, Modifier.weight(1f), color = if (overdue) Amber else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(duration, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            if (columns.wide) {
                Text(status, Modifier.width(columns.status).padding(horizontal = 6.dp).testTag("gantt-status-${stage.id}"),
                    color = if (overdue) Amber else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                Text(duration, Modifier.width(columns.duration).padding(horizontal = 6.dp).testTag("gantt-duration-${stage.id}"),
                    color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2)
            }
        } else Text((if (expanded) "− " else "+ ") + if (part == GanttPart.LABOR) "Mão de obra" else "Mat./serv.",
            Modifier.width(columns.name + columns.status + columns.duration).padding(start = 12.dp), color = color,
            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.width(columns.progress).fillMaxHeight().testTag(if (part == GanttPart.TOTAL) "gantt-progress-column-${stage.id}" else "gantt-progress-${part.key}-${stage.id}"), contentAlignment = Alignment.CenterEnd) {
            Text(value, Modifier.padding(end = 6.dp).testTag("gantt-${part.key}-${stage.id}"), color = color,
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
