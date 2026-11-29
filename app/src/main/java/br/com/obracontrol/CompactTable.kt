package br.com.obracontrol

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val MaterialRowTint = Color(0xFFF1EAF8)
internal val ServiceRowTint = Color(0xFFEAF1FB)
internal val LaborRowTint = Color(0xFFE5F4EE)
internal data class CompactColumn(val name: String, val width: Dp, val numeric: Boolean = false)

@Composable
internal fun CompactTableHeader(name: String, columns: List<CompactColumn>, scroll: ScrollState, leadingWidth: Dp = 132.dp) {
    Row(Modifier.fillMaxWidth().background(Navy).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(leadingWidth).padding(horizontal = 8.dp), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.weight(1f).horizontalScroll(scroll)) {
            columns.forEach { column -> Text(column.name, Modifier.width(column.width).padding(horizontal = 6.dp),
                color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold,
                textAlign = if (column.numeric) TextAlign.End else TextAlign.Start) }
        }
    }
}

@Composable
internal fun CompactTableRow(tag: String, name: String, subtitle: String, columns: List<CompactColumn>, values: List<String>,
    scroll: ScrollState, tint: Color, leadingWidth: Dp = 132.dp, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(tint).testTag(tag).padding(vertical = 3.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(leadingWidth).padding(horizontal = 8.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) Text(subtitle, fontSize = 10.sp, lineHeight = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
                columns.zip(values).forEachIndexed { index, (column, value) ->
                    Text(value, Modifier.width(column.width).padding(horizontal = 6.dp).testTag("$tag-value-$index"),
                        fontSize = 12.sp, lineHeight = 15.sp, color = if (column.numeric) Navy else Muted,
                        textAlign = if (column.numeric) TextAlign.End else TextAlign.Start,
                        fontWeight = if (column.numeric) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        actions()
    }
}
