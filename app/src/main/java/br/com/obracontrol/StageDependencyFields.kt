package br.com.obracontrol

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Composable
internal fun StageDependencyFields(project: Project, stageId: String, selected: List<String>, change: (List<String>) -> Unit) {
    val schedule = remember(project) { ActivitySchedule(project) }
    val forbidden = remember(schedule, stageId) { schedule.stageSuccessorsOf(stageId) + stageId }
    Text("Etapas anteriores", fontWeight = FontWeight.Bold)
    Detail("Término → início: a etapa começa no dia seguinte ao fim da última anterior. O término real tem prioridade. A sequência e os intervalos das atividades são mantidos ao deslocar a etapa. Datas próprias e reais continuam registradas.")
    selected.forEach { id ->
        val stage = project.stages.firstOrNull { it.id == id }
        Row(Modifier.fillMaxWidth().testTag("stage-predecessor-$id"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stage?.name ?: "Etapa indisponível", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("Término: ${(stage?.actualEnd ?: schedule.vertices[stageFinishKey(id)]?.endExclusive?.calendarShift(-1)).dateOr()}", fontSize = 11.sp)
            }
            TextButton(onClick = { change(selected - id) }, modifier = Modifier.testTag("remove-stage-predecessor-$id")) { Text("Remover vínculo", fontSize = 11.sp) }
        }
    }
    val choices = schedule.orderedStages().filter { it.id !in selected && it.id !in forbidden }
    if (choices.isNotEmpty() && selected.size < 50) Select("Etapa anterior (término → início)", "",
        listOf("" to "Adicionar etapa anterior") + choices.map { it.id to it.name }) {
        if (it.isNotEmpty() && it !in selected) change(selected + it)
    }
}
