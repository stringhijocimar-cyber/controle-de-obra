package br.com.obracontrol

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal fun LocalDate?.ganttShortDate() = this?.format(DateTimeFormatter.ofPattern("dd/MM/yy")) ?: "—"

@Composable
internal fun GanttItemCells(name: String, values: List<String>, width: Dp, scroll: ScrollState,
    color: Color, header: Boolean = false, tag: String = "", description: String = "", open: () -> Unit = {}) {
    val nameWidth = (width * 0.4f).coerceIn(88.dp, 180.dp)
    val scale = maxOf(1f, LocalDensity.current.fontScale)
    val widths = listOf(72.dp, 44.dp, 64.dp, 64.dp, 130.dp)
    Row(Modifier.width(width).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(nameWidth).then(if (header) Modifier else Modifier.clickable(onClick = open))
            .padding(horizontal = 6.dp).testTag(tag).semantics { contentDescription = description.ifBlank { name } },
            color = if (header) color else Navy, style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold, maxLines = if (header) 1 else 2, overflow = TextOverflow.Ellipsis)
        Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
            values.forEachIndexed { index, value ->
                Text(value, Modifier.width(widths[index] * scale).padding(horizontal = 4.dp),
                    color = if (header || index < 2) color else Muted, style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (header || index == 0) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
