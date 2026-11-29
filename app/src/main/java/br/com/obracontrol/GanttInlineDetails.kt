package br.com.obracontrol

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun GanttInlineHeading(title: String, value: String, color: Color, tag: String, link: (() -> Unit)? = null, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(28.dp * maxOf(1f, LocalDensity.current.fontScale)).background(color).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = Navy, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        if (link != null) TextButton(onClick = link, modifier = Modifier.fillMaxHeight().testTag("$tag-links"), contentPadding = PaddingValues(2.dp)) { Text("Vínculos", style = MaterialTheme.typography.labelSmall) }
        TextButton(onClick = open, modifier = Modifier.fillMaxHeight().testTag(tag), contentPadding = PaddingValues(2.dp)) { Text("Lista +", style = MaterialTheme.typography.labelSmall) }
    }
}

@Composable
internal fun GanttInlineColumns(width: Dp, scroll: ScrollState, color: Color, labor: Boolean, scale: Float) {
    Row(Modifier.fillMaxWidth().height(24.dp * scale).background(if (labor) LaborRowTint else Mist)) {
        GanttItemCells(if (labor) "Atividade" else "Material/serv.",
            listOf("Valor", "%", if (labor) "Início" else "Previsão", if (labor) "Término" else "Recebido", if (labor) "Vínculo / entrega" else "Pagamento"),
            width, scroll, color, header = true)
    }
}
