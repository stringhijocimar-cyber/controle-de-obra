package br.com.obracontrol

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun StageLaborScreen(project: Project, stageId: String, navigate: (String) -> Unit) {
    val stage = project.stages.firstOrNull { it.id == stageId }
    if (stage == null) { ObraList { item { Detail("Etapa não encontrada.") } }; return }
    val balance = remember(project) { Balance(project) }
    val allocation = stage.laborAllocation()
    val schedule = remember(project) { ActivitySchedule(project) }
    val criticalPath = remember(schedule) { CriticalPath(schedule) }
    val paid = balance.paid(CostKind.LABOR, stageId)
    val scroll = rememberScrollState()
    val columns = listOf(CompactColumn("Estimado", 100.dp, true), CompactColumn("Critério", 82.dp),
        CompactColumn("Avanço", 60.dp), CompactColumn("Previsto", 150.dp), CompactColumn("Realizado", 150.dp), CompactColumn("Entrega necessária", 200.dp), CompactColumn("Folga", 80.dp))
    LazyColumn(Modifier.fillMaxSize().testTag("labor-table-list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            Heading(stage.name, "Mão de obra · atividades da etapa")
            Text("Etapa: ${stage.budget.costText()} · Pago: ${paid.brl()} · A pagar: ${stage.budget?.let { (it - paid).coerceAtLeast(0) }.costText()}",
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { navigate("atividade/$stageId/nova") }, modifier = Modifier.height(32.dp).testTag("labor-add-$stageId")) { Text("Nova atividade") }
                TextButton(onClick = { navigate("atividades-novas/$stageId") }, modifier = Modifier.height(32.dp).testTag("labor-batch-$stageId")) { Text("Adicionar várias") }
                TextButton(onClick = { navigate("etapa/$stageId") }, modifier = Modifier.height(32.dp).testTag("labor-stage-budget-$stageId")) { Text("Valor da etapa") }
                TextButton(onClick = { navigate("custo/LABOR/$stageId") }, modifier = Modifier.height(32.dp).testTag("labor-stage-payments-$stageId")) { Text("Pagamentos da etapa") }
                TextButton(onClick = { navigate("agenda") }, modifier = Modifier.height(32.dp)) { Text("Agenda") }
            }
            Text("Valores em branco recebem o saldo da etapa em partes iguais. Valores próprios são preservados. Os centavos são ajustados no rateio.", fontSize = 11.sp, color = Muted)
            if (stage.requiredPurchaseIds.isNotEmpty()) Text(project.materialAvailability(stage).text,
                Modifier.testTag("labor-material-release-${stage.id}"), color = if (project.materialAvailability(stage).confirmed) Green else Amber, fontSize = 12.sp)
            if (stage.budget == null) Text("Informe o valor da etapa para calcular o rateio.", color = Amber, fontSize = 12.sp)
            if (allocation.excess > 0) Text("Valores informados acima da etapa: ${allocation.excess.brl()}. Confira os valores ou a estimativa da etapa.", color = Amber, fontSize = 12.sp)
            if ((allocation.undistributed ?: 0) > 0) Text("Saldo ainda sem atividade: ${allocation.undistributed.costText()}", color = Amber, fontSize = 12.sp)
            Text("Verde: mão de obra. Deslize as colunas para ver prazos e avanço. O total financeiro é o da etapa.", fontSize = 11.sp, color = Muted)
        }
        if (allocation.rows.isEmpty()) item { Text("Nenhuma atividade cadastrada. Adicione uma ou várias descrições para detalhar a mão de obra.", fontSize = 13.sp) }
        if (allocation.rows.isNotEmpty()) stickyHeader { CompactTableHeader("Atividade", columns, scroll) }
        items(schedule.orderedActivities(stage), key = { it.activity.id }) { row ->
            val activity = row.activity
            CompactTableRow("labor-row-${activity.id}", activity.name, stage.name, columns,
                listOf(row.amount.costText(), if (row.automatic) "Rateado" else if (activity.cost != null) "Informado" else "Sem valor",
                    "${activity.progress}%", schedule.period(stage.id, activity.id)?.dates() ?: UNDEFINED, activity.actual?.dates() ?: UNDEFINED,
                    project.materialAvailability(stage, activity).let { material -> if (material.purchases.isEmpty()) "—" else material.purchases.joinToString("; ") { it.name } + "\n" + material.text }, criticalPath.activitySlack(stage.id, activity.id)?.let { "$it d" } ?: UNDEFINED),
                scroll, LaborRowTint) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { navigate("atividade/$stageId/${activity.id}") }, modifier = Modifier.height(32.dp).testTag("labor-edit-${activity.id}"), contentPadding = PaddingValues(4.dp)) { Text("Editar atividade", fontSize = 11.sp) }
                    TextButton(onClick = { navigate("custo/LABOR/$stageId") }, modifier = Modifier.height(32.dp).testTag("labor-payments-${activity.id}"), contentPadding = PaddingValues(4.dp)) { Text("Pagamentos da etapa", fontSize = 11.sp) }
                }
            }
        }
        if (allocation.rows.isNotEmpty()) item {
            Text("Atividades: ${allocation.knownTotal.brl()}${if (allocation.partial) " + valores a definir" else ""} · Avanço da mão de obra: ${stage.laborProgress}%",
                Modifier.testTag("labor-allocation-total"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun LaborActivityEditor(project: Project, stageId: String, id: String, save: (Project) -> Unit,
    navigate: (String) -> Unit, back: () -> Unit) {
    val stage = project.stages.firstOrNull { it.id == stageId }
    if (stage == null) { ObraList { item { Detail("Etapa não encontrada.") } }; return }
    val existing = stage.activities.firstOrNull { it.id == id }
    if (id != "nova" && existing == null) { ObraList { item { Detail("Atividade não encontrada.") } }; return }
    val draftId = rememberSaveable(stageId, id) { newId() }
    val activity = existing ?: LaborActivity(id = draftId, progress = stage.laborProgress)
    var name by rememberSaveable { mutableStateOf(activity.name) }
    var cost by rememberSaveable { mutableStateOf(activity.cost.moneyInput()) }
    var progress by rememberSaveable { mutableStateOf(activity.progress.toString()) }
    var start by rememberSaveable { mutableStateOf(activity.plannedStart.dateText()) }
    var end by rememberSaveable { mutableStateOf(activity.plannedEnd.dateText()) }
    var actualStart by rememberSaveable { mutableStateOf(activity.actualStart.dateText()) }
    var actualEnd by rememberSaveable { mutableStateOf(activity.actualEnd.dateText()) }
    var notes by rememberSaveable { mutableStateOf(activity.notes) }
    var predecessorKeys by rememberSaveable { mutableStateOf(ArrayList(activity.predecessors.map { it.key })) }
    var requiredPurchaseIds by rememberSaveable { mutableStateOf(ArrayList(activity.requiredPurchaseIds)) }
    val schedule = remember(project) { ActivitySchedule(project) }
    val forbidden = remember(schedule, stageId, activity.id) { schedule.successorsOf(ActivityRef(stageId, activity.id)) + ActivityRef(stageId, activity.id) }
    fun read() = activity.copy(name = name.trim(), cost = parseMoney(cost), progress = progress.toIntOrNull()
        ?: throw IllegalArgumentException("Informe o avanço de 0 a 100%."), plannedStart = parseDate(start), plannedEnd = parseDate(end),
        actualStart = parseDate(actualStart), actualEnd = parseDate(actualEnd), notes = notes.trim(),
        predecessors = predecessorKeys.map { key -> requireNotNull(schedule.nodes.keys.firstOrNull { it.key == key }) { "A atividade anterior não existe mais." } },
        requiredPurchaseIds = requiredPurchaseIds.toList())
    fun persist() { save(project.recordLaborActivity(stageId, read())) }
    Form(remove = if (existing == null) null else ({ save(project.removeLaborActivity(stageId, id)); back() }),
        deletePrompt = "Excluir esta atividade? Seus vínculos serão removidos das sucessoras e o saldo rateado será redistribuído entre as demais atividades sem valor próprio.",
        save = { persist(); back() }) {
        Heading(stage.name, "Atividade de mão de obra")
        Field("Nome da atividade", name, { name = it })
        Field("Valor próprio da atividade (R$)", cost, { cost = it }, KeyboardType.Decimal)
        Detail("Deixe em branco para receber o rateio automático do saldo da etapa. Um valor informado permanece fixo.")
        val preview = runCatching { read() }.getOrNull()?.let { draft -> stage.copy(activities = stage.activities.upsert(draft, LaborActivity::id)).laborAllocation().rows.first { it.activity.id == draft.id } }
        LedgerLine("Valor da etapa", stage.budget.costText())
        LedgerLine("Estimativa desta atividade", preview?.amount.costText())
        Field("Avanço da atividade (%)", progress, { progress = it; if (it.toIntOrNull()?.let { p -> p in 0..99 } == true) actualEnd = "" }, KeyboardType.Number)
        Check("Atividade concluída", progress.toIntOrNull() == 100) { completed ->
            progress = if (completed) "100" else "0"
            actualEnd = if (completed) actualEnd.ifBlank { LocalDate.now().dateText() } else ""
        }
        Detail("O avanço inicial acompanha a etapa; ajuste conforme a execução. O avanço da mão de obra passa a considerar as atividades e seus valores estimados.")
        CalendarField("Início previsto da atividade", start, { start = it })
        CalendarField("Fim previsto da atividade", end, { end = it })
        Detail("Sem datas próprias, o Gantt usa o prazo previsto da etapa.")
        Text("Vínculos término → início", fontWeight = FontWeight.Bold)
        Detail("A próxima atividade começa no dia seguinte ao término da anterior, respeitando um início próprio mais tarde e mantendo sua duração. A previsão acompanha as alterações da anterior. Datas reais e pagamentos são preservados.")
        predecessorKeys.forEach { key ->
            val previous = schedule.nodes.values.firstOrNull { it.ref.key == key }
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(previous?.label ?: "Atividade anterior indisponível", Modifier.weight(1f), fontSize = 12.sp)
                TextButton(onClick = { predecessorKeys = ArrayList(predecessorKeys - key) }) { Text("Remover") }
            }
        }
        val options = schedule.nodes.values.filter { it.ref !in forbidden && it.ref.key !in predecessorKeys }
        if (options.isNotEmpty() && predecessorKeys.size < 50) Select("Atividade anterior (término → início)", "",
            listOf("" to "Adicionar vínculo") + options.map { it.ref.key to it.label }) { selected ->
            if (selected.isNotEmpty() && selected !in predecessorKeys) predecessorKeys = ArrayList(predecessorKeys + selected)
        }
        MaterialRequirementFields(project, requiredPurchaseIds, stage.requiredPurchaseIds) { requiredPurchaseIds = ArrayList(it) }
        if (predecessorKeys.isNotEmpty() || requiredPurchaseIds.isNotEmpty() || stage.requiredPurchaseIds.isNotEmpty() || stage.predecessorStageIds.isNotEmpty()) {
            val linkedPeriod = runCatching { read() }.getOrNull()?.let { draft ->
                runCatching { ActivitySchedule(project.copy(stages = project.stages.upsert(stage.copy(
                    activities = stage.activities.upsert(draft, LaborActivity::id)), Stage::id))).period(stageId, draft.id) }.getOrNull()
            }
            LedgerLine("Previsão com vínculos", linkedPeriod?.dates() ?: "Defina as datas das atividades e entregas anteriores")
        }
        CalendarField("Início real da atividade", actualStart, { actualStart = it })
        CalendarField("Fim real da atividade", actualEnd, { actualEnd = it; if (it.isNotBlank()) progress = "100" })
        Field("Observações da atividade", notes, { notes = it }, multiline = true)
        if (existing != null) TextButton(onClick = { submit { persist(); navigate("custo/LABOR/$stageId") } }) { Text("Salvar e abrir pagamentos da etapa") }
    }
}

@Composable
internal fun LaborActivitiesBatchEditor(project: Project, stageId: String, save: (Project) -> Unit, back: () -> Unit) {
    val stage = project.stages.firstOrNull { it.id == stageId }
    if (stage == null) { ObraList { item { Detail("Etapa não encontrada.") } }; return }
    var names by rememberSaveable { mutableStateOf("") }
    var initialProgress by rememberSaveable { mutableStateOf(stage.laborProgress.toString()) }
    val ids = rememberSaveable { ArrayList((0 until 50).map { newId() }) }
    Form(save = {
        val lines = names.lines().map(String::trim).filter(String::isNotBlank)
        require(lines.size in 1..50) { "Informe de 1 a 50 atividades, uma por linha." }
        val progress = initialProgress.toIntOrNull() ?: throw IllegalArgumentException("Informe o avanço inicial de 0 a 100%.")
        save(project.recordLaborActivities(stageId, lines.mapIndexed { index, name -> LaborActivity(id = ids[index], name = name, progress = progress) }))
        back()
    }) {
        Heading(stage.name, "Adicionar atividades com rateio automático")
        LedgerLine("Valor da etapa", stage.budget.costText())
        Field("Atividades (uma por linha)", names, { names = it }, multiline = true)
        Field("Avanço inicial (%)", initialProgress, { initialProgress = it }, KeyboardType.Number)
        Detail("As atividades entram sem valor próprio. O saldo da etapa é dividido igualmente entre todas as atividades sem valor, incluindo as já cadastradas. Depois você pode editar valores, avanço e datas.")
    }
}
