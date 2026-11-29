package br.com.obracontrol

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val CriticalRed = Color(0xFFB3261E)

@Composable
internal fun CriticalPathDialog(path: CriticalPath, highlight: Boolean, change: (Boolean) -> Unit, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, modifier = Modifier.testTag("critical-path-dialog"), title = { Text("Caminho crítico do projeto") },
        text = {
            Column(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.6f).dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(path.summary, fontWeight = FontWeight.Bold, color = if (path.complete) CriticalRed else Amber)
                Check("Destacar no Gantt", highlight, change)
                Text("Itens com folga zero controlam o término calculado. Vermelho destaca esses itens e seus vínculos; as cores das três barras continuam indicando a evolução. Pode haver frentes críticas paralelas.", fontSize = 12.sp)
                Text("CPM em dias corridos, a partir das datas, durações, etapas anteriores e entregas necessárias. Confirme as datas reais. Datas ou durações ausentes tornam o resultado parcial.", fontSize = 11.sp, color = Muted)
                path.items.forEach { node ->
                    Column(Modifier.fillMaxWidth().testTag("critical-item-${node.key}")) {
                        Text(node.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = CriticalRed)
                        Text("${node.period?.dates() ?: UNDEFINED} · ${if (node.durationDays == 0L) "Marco" else "${node.durationDays} d"} · Folga: 0 d", fontSize = 11.sp)
                    }
                }
                if (path.items.isEmpty()) Text("Nenhum item crítico calculado com os dados atuais.", fontSize = 12.sp)
                if (path.unresolved.isNotEmpty()) {
                    Text("Datas ou duração a definir", fontWeight = FontWeight.Bold, color = Amber)
                    path.unresolved.forEach { Text(it.label, fontSize = 11.sp) }
                }
            }
        }, confirmButton = { TextButton(onClick = close) { Text("Fechar") } })
}
