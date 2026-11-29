package br.com.obracontrol

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

internal val MaterialArrival = Color(0xFF7B4BA3)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StageGantt(
    project: Project, spend: LaborSpendCalendar, today: LocalDate, scroll: ScrollState, edit: (String) -> Unit,
    scale: GanttScale, changeScale: (GanttScale) -> Unit, navigate: (String) -> Unit,
) {
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var zoomName by rememberSaveable { mutableStateOf(GanttZoom.AUTO.name) }
    var zoomAnchor by remember { mutableStateOf<Float?>(null) }
    var help by rememberSaveable { mutableStateOf(false) }
    var criticalDialog by rememberSaveable { mutableStateOf(false) }
    var highlightCritical by rememberSaveable { mutableStateOf(true) }
    val criticalPath = remember(project) { CriticalPath(ActivitySchedule(project)) }
    var selectedStage by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedStages by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var expandedLaborStages by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    fun expand(id: String) { if (id !in expandedStages) expandedStages = ArrayList(expandedStages + id) }
    fun toggleMaterials(id: String) {
        expandedStages = ArrayList(if (id in expandedStages) expandedStages - id else expandedStages + id)
    }
    fun expandLabor(id: String) { if (id !in expandedLaborStages) expandedLaborStages = ArrayList(expandedLaborStages + id) }
    fun toggleLabor(id: String) { expandedLaborStages = ArrayList(if (id in expandedLaborStages) expandedLaborStages - id else expandedLaborStages + id) }
    fun openLinked(route: String) {
        if (route.startsWith("materiais-etapa/")) { selectedStage = null; expand(route.substringAfter('/')) }
        if (route.startsWith("mao-obra/")) { selectedStage = null; expandLabor(route.substringAfter('/')) }
        if (route.startsWith("vinculos/")) { selectedStage = null; expandLabor(route.split('/')[1]) }
        navigate(route)
    }
    val deliveryBindings = remember(project.stages) { buildMap {
        project.stages.forEach { stage ->
            stage.requiredPurchaseIds.forEach { id -> put("${id.length}:$id${stageOptionKey(stage.id)}", DeliveryLaborTarget(stage.id)) }
            stage.activities.forEach { activity -> activity.requiredPurchaseIds.forEach { id ->
                val target = DeliveryLaborTarget(stage.id, activity.id)
                put("${id.length}:$id${target.key}", target)
            } }
        }
    } }
    var previousBindings by rememberSaveable { mutableStateOf(ArrayList(deliveryBindings.keys)) }
    LaunchedEffect(deliveryBindings) {
        deliveryBindings.filterKeys { it !in previousBindings }.values.forEach { target ->
            expand(target.stageId)
            if (target.activityId != null) expandLabor(target.stageId)
        }
        previousBindings = ArrayList(deliveryBindings.keys)
    }
    val detailRows = remember(project, spend, today) { project.ganttRows(today, spend) }
    fun selectScale(next: GanttScale) { zoomName = GanttZoom.AUTO.name; zoomAnchor = 0f; changeScale(next) }
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).testTag("gantt-scale-selector"),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (fullScreen) CompactChartTabs(GanttScale.entries.map { it.label }, scale.ordinal) { selectScale(GanttScale.entries[it]) }
                    else ViewTabs(GanttScale.entries.map { it.label }, scale.ordinal) { selectScale(GanttScale.entries[it]) }
                }
                if (!fullScreen) TextButton(onClick = { fullScreen = true }, modifier = Modifier.testTag("gantt-full-screen")) { Text("Tela cheia") }
            }
            if (!fullScreen) Text("Preto: total · Roxo: materiais/serviços · Verde: mão de obra. Sólido: concluído; suave: restante.",
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelSmall, color = Muted)
            if (!fullScreen && project.unlinkedMaterials > 0) Text("${project.unlinkedMaterials} material(is)/serviço(s) sem etapa vinculada.",
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelSmall, color = Amber)
            if (deliveryBindings.isNotEmpty()) Text("${deliveryBindings.size} vínculo(s) entrega → mão de obra · Abra materiais e atividades para ver as setas.",
                Modifier.padding(horizontal = 16.dp).testTag("gantt-delivery-link-summary"), style = MaterialTheme.typography.labelSmall, color = Green)
            Box(Modifier.weight(1f)) {
                StageGanttChart(project, spend, today, scroll, { fullScreen = false; edit(it) }, scale, listState,
                    GanttZoom.valueOf(zoomName), zoomAnchor, { next, anchor -> zoomAnchor = anchor; zoomName = next.name },
                    { zoomAnchor = null }, { help = true }, { selectedStage = it }, expandedStages, ::toggleMaterials, ::openLinked,
                    expandedLaborStages, ::toggleLabor, criticalPath, highlightCritical, { criticalDialog = true })
            }
        }
        if (criticalDialog) CriticalPathDialog(criticalPath, highlightCritical, { highlightCritical = it }, { criticalDialog = false })
        if (help) GanttHelp { help = false }
        selectedStage?.let { id -> detailRows.firstOrNull { it.stage.id == id }?.let { row ->
            GanttStageDetails(project, row, project.stageProgress(row.stage), today, { selectedStage = null }, {
                selectedStage = null; fullScreen = false; edit(id)
            }, ::openLinked, { selectedStage = null; expand(id) }, { selectedStage = null; expandLabor(id) })
        } }
    }
    if (fullScreen) FullScreenChart("Gantt · evolução por etapa", { fullScreen = false }, content) else content()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StageGanttChart(
    project: Project, spend: LaborSpendCalendar, today: LocalDate, scroll: ScrollState, edit: (String) -> Unit, scale: GanttScale, listState: LazyListState,
    zoom: GanttZoom, zoomAnchor: Float?, changeZoom: (GanttZoom, Float) -> Unit, appliedZoom: () -> Unit,
    help: () -> Unit, inspect: (String) -> Unit, expandedStages: List<String>, toggleMaterials: (String) -> Unit,
    navigate: (String) -> Unit,
    expandedLaborStages: List<String>, toggleLabor: (String) -> Unit,
    criticalPath: CriticalPath, highlightCritical: Boolean, openCritical: () -> Unit,
) {
    val stages = project.stages
    val balance = remember(project) { Balance(project) }
    val schedule = remember(project) { ActivitySchedule(project) }
    val laborInfoScroll = rememberScrollState()
    val materialInfoScroll = rememberScrollState()
    val evolution = remember(project) { stages.associate { it.id to project.stageProgress(it) } }
    val rows = remember(project, spend, today) { project.ganttRows(today, spend) }
    val axis = remember(rows) { GanttAxis.from(rows) }
    if (axis == null) {
        ObraList(Modifier.testTag("gantt-undated-list")) {
            item {
                SheetCard {
                    TextButton(onClick = openCritical, modifier = Modifier.height(28.dp).testTag("gantt-critical-path")) { Text("Caminho crítico") }
                    Detail(if (stages.isEmpty()) "Cadastre a primeira etapa para montar o cronograma."
                        else "Informe as datas da etapa ou das entregas para montar a linha do tempo.")
                }
            }
            itemsIndexed(rows, key = { _, row -> row.stage.id }) { _, row ->
                SheetCard {
                    Heading(row.stage.name, "Datas a definir")
                    StageProgressReadout(row.stage.id, evolution.getValue(row.stage.id), bars = true,
                        materialAction = { toggleMaterials(row.stage.id) }, expanded = row.stage.id in expandedStages,
                        laborAction = { toggleLabor(row.stage.id) }, laborExpanded = row.stage.id in expandedLaborStages,
                        afterPart = { part ->
                    if (part == "execution" && row.stage.id in expandedLaborStages) {
                        TextButton(onClick = { navigate("mao-obra/${row.stage.id}") }, modifier = Modifier.testTag("gantt-labor-list-${row.stage.id}")) { Text("Atividades de mão de obra") }
                        schedule.orderedActivities(row.stage).forEach { allocation ->
                            TextButton(onClick = { navigate("atividade/${row.stage.id}/${allocation.activity.id}") }) { Text("${allocation.activity.name} · ${allocation.amount.costText()} · ${allocation.activity.progress}%") }
                        }
                    }
                    if (part == "materials" && row.stage.id in expandedStages) {
                        TextButton(onClick = { navigate("materiais-etapa/${row.stage.id}") }) { Text("Lista, adicionar e vincular") }
                        project.ganttPurchases(row.stage).forEach { order ->
                            GanttPurchaseCard(project, balance, order, navigate)
                        }
                    }
                    })
                    LedgerLine("Mão de obra", row.stage.budget.costText())
                    Row {
                        TextButton(onClick = { inspect(row.stage.id) }, modifier = Modifier.height(32.dp)) { Text("Detalhes da etapa") }
                        TextButton(onClick = { edit(row.stage.id) }, modifier = Modifier.height(32.dp)) { Text("Editar etapa") }
                    }
                }
            }
        }
        return
    }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val timeline = remember(axis, scale) { GanttTimeline(axis, scale) }
    val marker = today.takeIf { it in axis.start..axis.end }
    BoxWithConstraints(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        val columns = ganttColumns(maxWidth)
        val labelWidth = columns.leading
        val viewport = (maxWidth - labelWidth).value
        val automatic = timeline.automaticWidth(viewport)
        val chartWidth = zoom.width(viewport, timeline.preferredWidth, automatic).dp
        val fontScale = maxOf(1f, density.fontScale)
        val totalHeight = (if (density.fontScale > 1.3f) 56f else if (scale == GanttScale.DAYS) 40f else 36f).dp * fontScale
        val laneHeight = (if (density.fontScale > 1.3f || scale == GanttScale.DAYS) 32f else 24f).dp * fontScale
        LaunchedEffect(zoom, zoomAnchor, chartWidth) {
            zoomAnchor?.let { anchor ->
                withFrameNanos { }
                scroll.scrollTo((with(density) { chartWidth.toPx() } * anchor).roundToInt().coerceIn(0, scroll.maxValue))
                appliedZoom()
            }
        }
        fun chooseZoom(next: GanttZoom) {
            val anchor = if (next == GanttZoom.FIT) 0f else scroll.value / with(density) { chartWidth.toPx() }
            changeZoom(next, anchor)
        }
        val headerHeight = maxOf(18.dp, (18 * density.fontScale).dp) * timeline.rowCount
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                TextButton(onClick = { chooseZoom(GanttZoom.FIT) }, modifier = Modifier.height(32.dp).testTag("gantt-fit"), contentPadding = PaddingValues(5.dp)) { Text("Ajustar") }
                val smaller = zoom.next(viewport, timeline.preferredWidth, false, automatic)
                TextButton(enabled = smaller != null, onClick = { smaller?.let(::chooseZoom) }, modifier = Modifier.size(32.dp).testTag("gantt-zoom-out"), contentPadding = PaddingValues(0.dp)) { Text("−") }
                Text(zoom.label, Modifier.testTag("gantt-zoom-label"), style = MaterialTheme.typography.labelSmall, color = Muted)
                val larger = zoom.next(viewport, timeline.preferredWidth, true, automatic)
                TextButton(enabled = larger != null, onClick = { larger?.let(::chooseZoom) }, modifier = Modifier.size(32.dp).testTag("gantt-zoom-in"), contentPadding = PaddingValues(0.dp)) { Text("+") }
                if (marker != null) TextButton(onClick = {
                    val center = with(density) { (chartWidth.toPx() * axis.dayCenter(marker)).roundToInt() }
                    scope.launch { scroll.animateScrollTo((center - scroll.viewportSize / 2).coerceIn(0, scroll.maxValue)) }
                }, modifier = Modifier.height(32.dp).testTag("gantt-today"), contentPadding = PaddingValues(5.dp)) { Text("Ir para hoje", style = MaterialTheme.typography.labelSmall) }
                TextButton(onClick = help, modifier = Modifier.height(32.dp).testTag("gantt-help"), contentPadding = PaddingValues(5.dp)) { Text("Como ler", style = MaterialTheme.typography.labelSmall) }
            }
            TextButton(onClick = openCritical, modifier = Modifier.fillMaxWidth().height(28.dp).testTag("gantt-critical-path"), contentPadding = PaddingValues(0.dp)) {
                Text(criticalPath.summary, color = if (criticalPath.complete) CriticalRed else Amber, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (timeline.condensed) Detail("Período extenso: algumas datas intermediárias ficam ocultas para manter a leitura.")
            Surface(
                modifier = Modifier.fillMaxWidth().weight(1f).testTag("gantt-table"),
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(headerHeight).background(Navy), verticalAlignment = Alignment.CenterVertically) {
                        GanttColumnHeader(columns)
                        Box(Modifier.weight(1f).horizontalScroll(scroll)) {
                            DateAxis(timeline, chartWidth, headerHeight, scroll)
                        }
                    }
                    Box(Modifier.weight(1f)) {
                    LazyColumn(Modifier.fillMaxSize().testTag("gantt-stage-list"), state = listState) {
                        rows.forEachIndexed { index, row ->
                            val stage = row.stage
                            fun lane(part: GanttPart) {
                                item(key = "stage/${stage.id}/${part.key}") {
                                    val height = if (part == GanttPart.TOTAL) totalHeight else laneHeight
                                    val expanded = if (part == GanttPart.LABOR) stage.id in expandedLaborStages else stage.id in expandedStages
                                    val toggle = { if (part == GanttPart.LABOR) toggleLabor(stage.id) else toggleMaterials(stage.id) }
                                    Row(Modifier.fillMaxWidth().height(height)
                                        .testTag(if (part == GanttPart.TOTAL) "gantt-row-${stage.id}" else "gantt-lane-${part.key}-${stage.id}")
                                        .background(if (index % 2 == 0) Color.White else Mist), verticalAlignment = Alignment.CenterVertically) {
                                        GanttStageLaneCells(row, evolution.getValue(stage.id), columns, height, part,
                                            stage.laborProgress < 100 && row.planned?.end?.let { it < today } == true,
                                            { edit(stage.id) }, toggle, expanded, highlightCritical && stage.id in criticalPath.criticalStages)
                                        Box(Modifier.weight(1f).horizontalScroll(scroll)) {
                                            Box(Modifier.size(chartWidth, height).then(if (part == GanttPart.INPUTS) Modifier
                                                .testTag("gantt-material-lane-${stage.id}").clickable(role = Role.Button, onClick = toggle) else Modifier)) {
                                                StageBars(timeline, today, row, evolution.getValue(stage.id), chartWidth, height, part, highlightCritical && stage.id in criticalPath.criticalStages,
                                                    if (part == GanttPart.TOTAL) ({ inspect(stage.id) }) else toggle)
                                            }
                                        }
                                    }
                                }
                            }
                            lane(GanttPart.TOTAL)
                            lane(GanttPart.INPUTS)
                            if (stage.id in expandedStages) {
                                val orders = project.ganttPurchases(stage).sortedWith(compareBy(nullsLast()) { it.availabilityDate })
                                item(key = "materials-header-${stage.id}") {
                                    GanttInlineHeading("Materiais/serviços · ${orders.size}", "◇ Previsto · ◆ Real", Mist,
                                        "gantt-material-list-${stage.id}") { navigate("materiais-etapa/${stage.id}") }
                                    if (orders.isNotEmpty()) GanttInlineColumns(labelWidth, materialInfoScroll, MaterialArrival, false, fontScale)
                                }
                                items(orders, key = { deliveryRowKey(stage.id, it.id) }) { order ->
                                    GanttDeliveryRow(order, timeline, today, labelWidth, chartWidth, scroll, materialInfoScroll,
                                        if (order.stageId == stage.id) order.id else "${stage.id}-${order.id}", highlightCritical && order.id in criticalPath.criticalMaterials) { navigate("entrega/${order.id}") }
                                }
                            }
                            lane(GanttPart.LABOR)
                            if (stage.id in expandedLaborStages) {
                                val allocation = stage.laborAllocation()
                                val activities = schedule.orderedActivities(stage)
                                item(key = "labor-header-${stage.id}") {
                                    GanttInlineHeading("Mão de obra · ${allocation.rows.size}", stage.budget.costText(), LaborRowTint,
                                        "gantt-labor-list-${stage.id}", link = { navigate("vinculos/${stage.id}") }) { navigate("mao-obra/${stage.id}") }
                                    if (allocation.rows.isNotEmpty()) GanttInlineColumns(labelWidth, laborInfoScroll, Green, true, fontScale)
                                }
                                items(activities, key = { ActivityRef(stage.id, it.activity.id).rowKey }) { activity ->
                                    GanttLaborRow(stage, activity, timeline, today, labelWidth, chartWidth, scroll, laborInfoScroll,
                                        schedule.period(stage.id, activity.activity.id), schedule.dependencyText(stage, activity.activity), highlightCritical && ActivityRef(stage.id, activity.activity.id) in criticalPath.criticalActivities) {
                                        navigate("atividade/${stage.id}/${activity.activity.id}") }
                                }
                            }
                            item(key = "end-${stage.id}") { HorizontalDivider(color = Line) }
                        }
                    }
                    GanttDependencyOverlay(schedule, timeline.axis, listState, labelWidth, chartWidth, scroll, criticalPath.takeIf { highlightCritical })
                    }

                }
            }
        }
    }
}

@Composable
private fun StageProgressReadout(id: String, progress: StageProgress, bars: Boolean = false,
    materialAction: (() -> Unit)? = null, expanded: Boolean = false,
    laborAction: (() -> Unit)? = null, laborExpanded: Boolean = false, afterPart: @Composable (String) -> Unit = {}) {
    val items = listOf(
        Triple("Total", progress.general, Color.Black) to "general",
        Triple("Mat./serv.", progress.materials, MaterialArrival) to "materials",
        Triple("Mão de obra", progress.execution.toDouble(), Green) to "execution")
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { (item, key) ->
            val action = when (key) { "materials" -> materialAction; "execution" -> laborAction; else -> null }
            val open = if (key == "materials") expanded else laborExpanded
            Row(Modifier.fillMaxWidth().then(if (action != null) Modifier.heightIn(min = 24.dp)
                .clickable(onClickLabel = "Abrir ou fechar ${item.first}", role = Role.Button, onClick = action)
                .testTag(if (key == "materials") "gantt-materials-toggle-$id" else "gantt-labor-toggle-$id") else Modifier), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text((if (action != null) if (open) "− " else "+ " else "") + item.first, Modifier.weight(1f),
                    color = if (action != null) item.third else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.second?.let(::stagePercent) ?: "—", Modifier.testTag("gantt-$key-$id"),
                    color = item.third, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
            if (bars && key == "general") Canvas(Modifier.fillMaxWidth().height(12.dp).testTag("gantt-meter-$key-$id")) {
                drawSummaryBar(0f, 0f, size.width, ((item.second ?: 0.0) / 100).toFloat().coerceIn(0f, 1f))
            }
            else if (bars) LinearProgressIndicator(progress = { ((item.second ?: 0.0) / 100).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).testTag("gantt-meter-$key-$id"), color = item.third,
                trackColor = item.third.copy(alpha = 0.18f), gapSize = 0.dp, drawStopIndicator = {})
            afterPart(key)
        }
    }
}

@Composable
private fun DateAxis(timeline: GanttTimeline, width: Dp, height: Dp, scroll: ScrollState) {
    val visibleStart = with(LocalDensity.current) { scroll.value.toDp() }
    val rowHeight = height / timeline.rowCount
    Column(Modifier.size(width, height).testTag("gantt-calendar-header")) {
        repeat(timeline.rowCount) { index ->
            val bands = timeline.bands(index, width.value)
            Box(Modifier.width(width).height(rowHeight).background(if (index % 2 == 0) Navy else Color(0xFF254655))) {
                Canvas(Modifier.matchParentSize()) {
                    for (band in bands) {
                        val x = size.width * timeline.axis.boundary(band.start)
                        drawLine(Color.White.copy(alpha = 0.3f), Offset(x, 0f), Offset(x, size.height), 0.8.dp.toPx())
                    }
                }
                bands.forEach { band ->
                    val left = width * timeline.axis.boundary(band.start)
                    val bandWidth = width * timeline.fraction(band)
                    if (bandWidth >= 18.dp) {
                        val labelWidth = minOf(bandWidth - 4.dp, if (index == 0) 95.dp else if (index == 1) 85.dp else 90.dp)
                        val x = maxOf(left + 2.dp, visibleStart + 2.dp).coerceAtMost(left + bandWidth - labelWidth)
                        Text(band.label, Modifier.align(Alignment.CenterStart).offset(x = x).width(labelWidth)
                            .testTag("gantt-${band.key}").semantics { contentDescription = band.description },
                            maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White,
                            fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun StageBars(timeline: GanttTimeline, asOf: LocalDate, row: GanttRow, progress: StageProgress,
    width: Dp, height: Dp, part: GanttPart, critical: Boolean, inspect: () -> Unit) {
    val axis = timeline.axis
    val allBars = row.progressBars(progress)
    val bars = allBars.filter { it.part == part }
    val description = buildString {
        append("Previsto ${row.plannedDates} · Realizado ${row.actualDates}")
        if (critical) append(" · Caminho crítico · Folga zero")
        allBars.forEach { append(" · ${it.part.label}: ${it.value}") }
        row.deliveries.forEach { item -> append(" · ${item.nature.label} ${item.name}: previsto ${item.expected.dateOr()}, recebido ${item.received.dateOr()}, ${item.progress}%") }
        append(" · Fim da execução previsto ${row.planned?.end.dateOr()}, real ${row.stage.actualEnd.dateOr()}")
        if (row.stage.hasRequiredDeliveries) append(" · Mão de obra vinculada a entregas")
        row.spend.forEach { append(" · ${it.status.label} ${it.amount.costText()} em ${it.date.dateOr()}") }
    }
    Canvas(Modifier.size(width, height).testTag(if (part == GanttPart.TOTAL) "gantt-bars-${row.stage.id}" else "gantt-bars-${part.key}-${row.stage.id}")
        .clickable(onClickLabel = "Ver datas e avanço da etapa", onClick = inspect).semantics { contentDescription = description }) {
        val lane = size.height
        repeat(1) { index ->
            drawRect(if (index % 2 == 0) Color(0xFFFAFCFE) else Color.White,
                Offset(0f, index * lane), Size(size.width, lane))
            if (index > 0) drawLine(Line.copy(alpha = 0.65f), Offset(0f, index * lane), Offset(size.width, index * lane), 0.5.dp.toPx())
        }
        timeline.gridDates(width.value).forEach { date ->
            val x = size.width * axis.boundary(date)
            drawLine(Line, Offset(x, 0f), Offset(x, size.height), 0.8.dp.toPx())
        }
        bars.forEachIndexed { index, bar ->
            val color = when (bar.part) { GanttPart.TOTAL -> Color.Black; GanttPart.LABOR -> Green; GanttPart.INPUTS -> MaterialArrival }
            val barHeight = 10.dp.toPx()
            val top = lane * index + (lane - barHeight) / 2f
            bar.period?.let { period ->
                val left = size.width * axis.boundary(period.start)
                val right = size.width * axis.boundary(period.end.plusDays(1))
                val totalWidth = (right - left).coerceAtLeast(1.dp.toPx())
                if (critical && part != GanttPart.INPUTS) drawRoundRect(CriticalRed, Offset(left - 1.dp.toPx(), top - 2.dp.toPx()), Size(totalWidth + 2.dp.toPx(), barHeight + 4.dp.toPx()), CornerRadius(3.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                if (bar.part == GanttPart.TOTAL) {
                    drawSummaryBar(left, top, totalWidth, bar.fraction)
                } else {
                    drawRoundRect(color.copy(alpha = 0.18f), Offset(left, top), Size(totalWidth, barHeight), CornerRadius(4.dp.toPx()))
                    if (bar.fraction > 0f) drawRoundRect(color, Offset(left, top), Size(totalWidth * bar.fraction, barHeight), CornerRadius(4.dp.toPx()))
                }
            }

        }
        asOf.takeIf { it in axis.start..axis.end }?.let {
            val x = size.width * axis.dayCenter(it)
            drawLine(Muted, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
        }
    }
}

/** A summary bracket spans the stage; its solid segment still represents physical completion. */
private fun DrawScope.drawSummaryBar(left: Float, top: Float, width: Float, fraction: Float) {
    val light = Color.Black.copy(alpha = 0.18f)
    val thickness = 4.dp.toPx()
    val capWidth = minOf(3.dp.toPx(), width / 2f)
    val capHeight = 10.dp.toPx()
    drawRect(light, Offset(left, top), Size(width, thickness))
    if (fraction > 0f) drawRect(Color.Black, Offset(left, top), Size(width * fraction, thickness))
    drawRect(if (fraction > 0f) Color.Black else light, Offset(left, top), Size(capWidth, capHeight))
    drawRect(if (fraction >= 1f) Color.Black else light, Offset(left + width - capWidth, top), Size(capWidth, capHeight))
}
