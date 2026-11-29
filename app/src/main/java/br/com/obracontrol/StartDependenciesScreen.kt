package br.com.obracontrol

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
internal fun StartDependenciesScreen(project: Project, stageId: String, activityId: String?, save: (Project) -> Unit, back: () -> Unit) {
    val stage = project.stages.firstOrNull { it.id == stageId }
    val activity = activityId?.let { id -> stage?.activities?.firstOrNull { it.id == id } }
    if (stage == null || (activityId != null && activity == null)) {
        ObraList { item { Detail("Etapa ou atividade não encontrada.") } }; return
    }
    var previous by rememberSaveable { mutableStateOf(ArrayList(activity?.predecessors?.map { it.key } ?: stage.predecessorStageIds)) }
    var deliveries by rememberSaveable { mutableStateOf(ArrayList(activity?.requiredPurchaseIds ?: stage.requiredPurchaseIds)) }
    val draft = runCatching { project.recordStartDependencies(stageId, activityId, previous, deliveries) }.getOrNull()
    Form(save = { save(project.recordStartDependencies(stageId, activityId, previous, deliveries)); back() }) {
        Heading(activity?.name ?: stage.name, if (activity == null) "Vínculos da etapa inteira" else "${stage.name} · Vínculos da atividade")
        StartDependencyFields(project, stageId, activityId, previous, deliveries,
            if (activity == null) emptyList() else stage.requiredPurchaseIds) { p, d -> previous = ArrayList(p); deliveries = ArrayList(d) }
        val schedule = draft?.let { ActivitySchedule(it) }
        val period = if (activity == null) schedule?.stagePeriods?.get(stageId) else schedule?.period(stageId, activity.id)
        LedgerLine("Previsão com vínculos", period?.dates() ?: "Datas a definir")
        Detail("Salve para atualizar o Gantt, a agenda e as previsões. A compra e seus pagamentos continuam no cadastro original.")
    }
}
