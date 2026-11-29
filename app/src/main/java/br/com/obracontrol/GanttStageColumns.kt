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
internal fun GanttStageCells(row: GanttRow, progress: StageProgress, columns: GanttColumns, height: Dp,
    overdue: Boolean, edit: () -> Unit, toggleLabor: () -> Unit, laborExpanded: Boolean,
    toggleMaterials: () -> Unit, materialsExpanded: Boolean) {
    val stage = row.stage
    val status = when {
        overdue -> "Atrasada"
        row.planned == null && row.actual == null -> "Datas a definir"
        else -> stage.status
    }
    val duration = if (row.totalPeriod == null) "A definir" else "${row.totalDays} d"
    @Composable fun StatusCell(modifier: Modifier) {
        Text(status, modifier.testTag("gantt-status-${stage.id}"), color = if (overdue) Amber else Muted,
            style = MaterialTheme.typography.labelSmall, maxLines = if (columns.wide) 2 else 1, overflow = TextOverflow.Ellipsis)
    }
    @Composable fun DurationCell(modifier: Modifier) {
        Text(duration, modifier.testTag("gantt-duration-${stage.id}").semantics {
            contentDescription = if (row.totalPeriod == null) "Prazo a definir" else "Prazo: ${row.totalDays} dias"
        }, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2)
    }
    Row(Modifier.width(columns.leading).height(height), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(columns.name).padding(horizontal = 6.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stage.name, Modifier.fillMaxWidth().heightIn(min = 32.dp)
                .clickable(onClickLabel = "Editar etapa", role = Role.Button, onClick = edit).testTag("gantt-edit-${stage.id}"),
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!columns.wide) {
                StatusCell(Modifier.fillMaxWidth())
                DurationCell(Modifier.fillMaxWidth())
            }
        }
        if (columns.wide) {
            StatusCell(Modifier.width(columns.status).padding(horizontal = 6.dp))
            DurationCell(Modifier.width(columns.duration).padding(horizontal = 6.dp))
        }
        GanttProgressColumn(stage.id, progress, columns.progress, height, toggleLabor, laborExpanded, toggleMaterials, materialsExpanded)
    }
}

@Composable
private fun GanttProgressColumn(id: String, progress: StageProgress, width: Dp, height: Dp,
    toggleLabor: () -> Unit, laborExpanded: Boolean, toggleMaterials: () -> Unit, materialsExpanded: Boolean) {
    val enlargedText = LocalDensity.current.fontScale > 1.3f
    val values = listOf(
        Triple("Total", progress.general, Color.Black) to "general",
        Triple("M.O.", progress.execution.toDouble(), Green) to "execution",
        Triple("Mat.", progress.materials, MaterialArrival) to "materials",
    )
    Column(Modifier.width(width).height(height).testTag("gantt-progress-column-$id")) {
        values.forEach { (item, key) ->
            val action: (() -> Unit)? = when (key) { "execution" -> toggleLabor; "materials" -> toggleMaterials; else -> null }
            val expanded = if (key == "execution") laborExpanded else materialsExpanded
            val name = when (key) { "execution" -> "Mão de obra"; "materials" -> "Materiais e serviços"; else -> "Total acumulado" }
            val amount = item.second?.let(::stagePercent) ?: "—"
            val label = (if (action != null) if (expanded) "− " else "+ " else "") + item.first
            val modifier = Modifier.fillMaxWidth().weight(1f).then(if (action == null) Modifier else Modifier
                .clickable(onClickLabel = "Abrir ou fechar $name", role = Role.Button, onClick = action)
                .testTag(if (key == "execution") "gantt-labor-toggle-$id" else "gantt-materials-toggle-$id")
                .semantics {
                    contentDescription = "$name: $amount"
                    stateDescription = if (expanded) "Lista aberta" else "Lista fechada"
                }).padding(horizontal = 5.dp)
            @Composable fun Label() { Text(label, color = item.third, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
            @Composable fun Value() { Text(amount, Modifier.testTag("gantt-$key-$id"), color = item.third,
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1) }
            if (enlargedText) Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Label(); Value()
            } else Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Label(); Value()
            }
        }
    }
}
