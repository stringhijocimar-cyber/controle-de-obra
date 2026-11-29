package br.com.obracontrol

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Composable
internal fun MaterialRequirementFields(project: Project, selected: List<String>, inherited: List<String> = emptyList(),
    change: (List<String>) -> Unit) {
    Text("Entregas necessárias", fontWeight = FontWeight.Bold)
    Detail("Vincule materiais ou serviços já cadastrados. A mão de obra pode começar na data da última entrega necessária, respeitando um início próprio mais tarde. O recebimento real substitui a previsão. Sem data de entrega, o prazo fica a definir.")
    (inherited + selected).distinct().forEach { id ->
        val order = project.purchases.firstOrNull { it.id == id }
        Row(Modifier.fillMaxWidth().testTag("required-delivery-$id"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(order?.name ?: "Compra indisponível", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text((if (id in inherited) "Da etapa · " else "") + order?.availabilityText().orEmpty(), fontSize = 11.sp,
                    color = if (order?.receivedDate != null) Green else Amber)
            }
            if (id !in inherited) TextButton(onClick = { change(selected - id) }, modifier = Modifier.testTag("remove-required-delivery-$id")) { Text("Remover entrega", fontSize = 11.sp) }
        }
    }
    val options = project.purchases.filter { it.id !in selected && it.id !in inherited }
    if (options.isNotEmpty() && selected.size < 50) Select("Entrega necessária para a mão de obra", "",
        listOf("" to "Adicionar entrega") + options.map { it.id to "${it.name} · ${it.availabilityDate.dateOr()}" }) {
        if (it.isNotEmpty() && it !in selected) change(selected + it)
    }
    if (project.purchases.isEmpty()) Detail("Cadastre a compra em Compras para selecionar sua entrega aqui.")
    if (inherited.isNotEmpty()) Detail("As entregas da etapa valem para todas as suas atividades. Edite esses vínculos na etapa.")
}
