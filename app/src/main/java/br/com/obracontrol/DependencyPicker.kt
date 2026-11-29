package br.com.obracontrol

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val DependencyType.color: Color get() = when (this) {
    DependencyType.MATERIAL -> MaterialArrival
    DependencyType.SERVICE -> Blue
    DependencyType.LABOR -> Green
}

@Composable
internal fun DependencyPicker(
    title: String, subtitle: String, options: List<DependencyOption>, selected: List<String>,
    inherited: Set<String> = emptySet(), limitStartLinks: Boolean = false,
    close: () -> Unit, apply: (List<String>) -> Unit,
) {
    var typeName by rememberSaveable { mutableStateOf("") }
    var stageId by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(ArrayList(selected)) }
    val type = DependencyType.entries.firstOrNull { it.name == typeName }
    val filtered = options.filteredDependencies(type, stageId, search)
    val resultsState = rememberLazyListState()
    LaunchedEffect(typeName, stageId, search) { resultsState.scrollToItem(0) }
    val stages = options.filter { type == null || it.type == type }.distinctBy { it.stageId }
        .map { (it.stageId ?: NO_DEPENDENCY_STAGE) to it.stageName }
    val byKey = options.associateBy { it.key }
    fun chooseType(value: DependencyType?) {
        typeName = value?.name.orEmpty()
        if (stageId.isNotBlank() && options.none { (value == null || it.type == value) && (it.stageId ?: NO_DEPENDENCY_STAGE) == stageId }) stageId = ""
    }
    val limitError = if (limitStartLinks && (picked.count { byKey[it]?.purchaseId != null } > 50 ||
            picked.count { byKey[it]?.type == DependencyType.LABOR } > 50)) "Use até 50 entregas e 50 anteriores por cadastro." else null
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val configuration = LocalConfiguration.current
        val compact = configuration.screenHeightDp < 600 || LocalDensity.current.fontScale > 1.3f
        val keyboard = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current
        val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        fun hideKeyboard() { keyboard?.hide(); focus.clearFocus() }
        val searchField: @Composable (Modifier) -> Unit = { modifier ->
            OutlinedTextField(search, { search = it }, label = { Text("Buscar por nome") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { hideKeyboard() }),
                modifier = modifier.testTag("dependency-search"))
        }
        Surface(Modifier.padding(if (compact) 8.dp else 12.dp).widthIn(max = 720.dp).fillMaxWidth()
            .height((configuration.screenHeightDp * if (compact) 0.96f else 0.88f).dp).imePadding().testTag("dependency-picker"),
            shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(if (keyboardOpen) 8.dp else if (compact) 12.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(if (compact || keyboardOpen) 4.dp else 8.dp)) {
                if (!keyboardOpen) Text(title, style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
                if (!compact && !keyboardOpen) Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!keyboardOpen && (limitStartLinks || options.map { it.type }.distinct().size > 1)) {
                    if (!compact) Text("Tipo", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = type == null, onClick = { chooseType(null) }, label = { Text("Todos", style = MaterialTheme.typography.labelMedium) }, modifier = Modifier.testTag("dependency-type-ALL"))
                        DependencyType.entries.forEach { value ->
                            FilterChip(selected = type == value, onClick = { chooseType(value) },
                                label = { Text(value.label, color = value.color, style = MaterialTheme.typography.labelMedium) }, modifier = Modifier.testTag("dependency-type-${value.name}"))
                        }
                    }
                }
                if (!keyboardOpen && compact && configuration.screenWidthDp >= 600) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { Select("Etapa", stageId, listOf("" to "Todas as etapas") + stages) { stageId = it } }
                    searchField(Modifier.weight(1f))
                } else {
                    if (!keyboardOpen) Select("Etapa", stageId, listOf("" to "Todas as etapas") + stages) { stageId = it }
                    searchField(Modifier.fillMaxWidth())
                }
                if (!keyboardOpen) Text("${picked.size} selecionado(s)${if (inherited.isNotEmpty()) " · ${inherited.size} da etapa" else ""}",
                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("dependency-count"))
                LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("dependency-options"), state = resultsState, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (filtered.isEmpty()) item {
                        Text("Nenhuma opção com estes filtros.", Modifier.padding(vertical = 12.dp))
                        TextButton(onClick = { typeName = ""; stageId = ""; search = "" }, modifier = Modifier.testTag("dependency-clear-filters")) { Text("Limpar filtros") }
                    }
                    filtered.groupBy { it.stageId }.forEach { (_, group) ->
                        item(key = "heading/${group.first().stageId?.let { "${it.length}:$it" } ?: "without-stage"}") {
                            Text(group.first().stageName, Modifier.padding(top = 10.dp, bottom = 4.dp),
                                fontWeight = FontWeight.Bold, color = Navy, style = MaterialTheme.typography.labelLarge)
                        }
                        items(group, key = { it.key }) { option ->
                            val locked = option.key in inherited
                            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("dependency-option-${option.key}")
                                .toggleable(value = locked || option.key in picked, enabled = !locked, role = Role.Checkbox,
                                    onValueChange = { checked -> picked = ArrayList(if (checked) (picked + option.key).distinct() else picked - option.key); hideKeyboard() }),
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = locked || option.key in picked, onCheckedChange = null, enabled = !locked)
                                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                    Text(option.title, fontWeight = FontWeight.SemiBold, color = option.type.color,
                                        style = MaterialTheme.typography.bodyMedium)
                                    Text((if (locked) "Da etapa · " else "") + option.detail,
                                        style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                            }
                        }
                    }
                }
                if (!keyboardOpen) limitError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (!keyboardOpen) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = close, modifier = Modifier.testTag("dependency-cancel")) { Text("Cancelar") }
                    Button(onClick = { apply(picked.toList()) }, enabled = limitError == null,
                        modifier = Modifier.testTag("dependency-apply")) { Text("Aplicar vínculos") }
                }
            }
        }
    }
}

@Composable
internal fun StartDependencyFields(project: Project, stageId: String, activityId: String? = null,
    previous: List<String>, required: List<String>, inherited: List<String> = emptyList(), change: (List<String>, List<String>) -> Unit) {
    val options = remember(project, stageId, activityId) { project.startDependencyOptions(stageId, activityId) }
    val byKey = remember(options) { options.associateBy { it.key } }
    val selected = required.map(::deliveryOptionKey) + previous.map { if (activityId == null) stageOptionKey(it) else "activity/$it" }
    val inheritedKeys = inherited.map(::deliveryOptionKey).toSet()
    var choosing by rememberSaveable { mutableStateOf(false) }
    Text("Vínculos de início", fontWeight = FontWeight.Bold)
    Detail("Escolha o tipo, filtre a etapa e marque os materiais, serviços ou a mão de obra anterior. A entrega libera o início no próprio dia; mão de obra anterior usa término → início.")
    OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth().testTag("start-links-picker")) { Text("Vincular material, serviço ou mão de obra") }
    (inheritedKeys + selected).forEach { key ->
        val option = byKey[key]
        Row(Modifier.fillMaxWidth().testTag(option?.purchaseId?.let { "required-delivery-$it" } ?: "start-link-$key"),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(option?.title ?: "Vínculo indisponível", fontWeight = FontWeight.SemiBold,
                    color = option?.type?.color ?: Muted, style = MaterialTheme.typography.bodySmall)
                Text((if (key in inheritedKeys) "Da etapa · " else "") + "${option?.stageName.orEmpty()} · ${option?.detail.orEmpty()}",
                    style = MaterialTheme.typography.labelSmall, color = Muted)
            }
            if (key in selected) TextButton(onClick = {
                if (option?.purchaseId != null) change(previous, required - option.purchaseId)
                else change(previous - (option?.previousActivity?.key ?: option?.previousStageId.orEmpty()), required)
            }) { Text("Remover", style = MaterialTheme.typography.labelSmall) }
        }
    }
    if (selected.isEmpty() && inherited.isEmpty()) Detail("Nenhum vínculo de início. Adicione uma entrega para ligar material e mão de obra no Gantt.")
    if (options.isEmpty()) Detail("Cadastre materiais e serviços em Compras, ou outras etapas e atividades de mão de obra para selecioná-los aqui.")
    if (inherited.isNotEmpty()) Detail("As entregas marcadas como Da etapa valem para todas as atividades. Edite a etapa para alterá-las.")
    if (choosing) DependencyPicker("Selecionar vínculos", "O início desta mão de obra depende dos itens marcados.", options, selected,
        inheritedKeys, limitStartLinks = true, close = { choosing = false }) { keys ->
        val chosen = keys.mapNotNull { byKey[it] }
        change(chosen.mapNotNull { it.previousStageId ?: it.previousActivity?.key }, chosen.mapNotNull { it.purchaseId })
        choosing = false
    }
}

@Composable
internal fun DeliveryLaborFields(project: Project, selected: List<String>, change: (List<String>) -> Unit) {
    val options = remember(project) { project.deliveryTargetOptions() }
    val byKey = remember(options) { options.associateBy { it.key } }
    var choosing by rememberSaveable { mutableStateOf(false) }
    Text("Mão de obra que aguarda esta entrega", fontWeight = FontWeight.Bold)
    Detail("Vincule a etapa inteira ou atividades específicas. A previsão da execução acompanha a entrega deste cadastro.")
    OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth().testTag("delivery-labor-picker")) { Text("Vincular mão de obra") }
    if (selected.isEmpty()) Detail("Nenhuma mão de obra vinculada a esta entrega.")
    selected.forEach { key -> byKey[key]?.let { option ->
        Row(Modifier.fillMaxWidth().testTag("delivery-target-$key"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(option.title, fontWeight = FontWeight.SemiBold, color = Green, style = MaterialTheme.typography.bodySmall)
                Text("${option.stageName} · ${option.detail}", style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = { change(selected - key) }) { Text("Remover", style = MaterialTheme.typography.labelSmall) }
        }
    } }
    if (choosing) DependencyPicker("Vincular mão de obra", "Selecione a etapa inteira ou as atividades que precisam desta entrega.",
        options, selected, close = { choosing = false }) { change(it); choosing = false }
}
