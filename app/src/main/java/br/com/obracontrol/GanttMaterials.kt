package br.com.obracontrol

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GanttPurchaseCard(project: Project, balance: Balance, order: Purchase, navigate: (String) -> Unit) {
    val paid = balance.paid(CostKind.MATERIAL, order.id)
    Column(Modifier.fillMaxWidth().background(if (order.nature == CostNature.MATERIAL) MaterialRowTint else ServiceRowTint)
        .testTag("gantt-purchase-${order.id}").padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(order.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(order.nature.label + order.supplier.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty(), fontSize = 11.sp, color = Muted)
        Text("Previsão: ${order.deliveryExpected.dateOr()} · ${if (order.nature == CostNature.SERVICE) "Concluído em" else "Recebido em"}: ${order.receivedDate.dateOr()}", fontSize = 12.sp)
        Text("${if (order.nature == CostNature.SERVICE) "Conclusão" else "Recebimento"}: ${stagePercent(order.receivedPercent.toDouble())}", fontSize = 12.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Pago: ${paid.brl()}", Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("A pagar: ${InstallmentBalance(order, paid).remaining.costText()}", Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Text("Próximo vencimento: ${project.purchaseNextDue(order).dateOr()}", fontSize = 11.sp, color = Muted)
        if (order.lines.isNotEmpty()) {
            Text("Itens desta compra", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
            order.lines.forEach { line ->
                Text("${line.name}" + line.quantity?.stripTrailingZeros()?.toPlainString()?.let { " · $it ${line.unit}" }.orEmpty(),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { navigate("entrega/${order.id}") }, modifier = Modifier.height(32.dp).testTag("gantt-delivery-links-${order.id}"), contentPadding = PaddingValues(3.dp)) { Text("Vincular mão de obra", fontSize = 11.sp) }
            TextButton(onClick = { navigate("entrega/${order.id}") }, modifier = Modifier.height(32.dp).testTag("gantt-delivery-edit-${order.id}"), contentPadding = PaddingValues(3.dp)) { Text("Editar entrega", fontSize = 11.sp) }
            TextButton(onClick = { navigate("compra/${order.id}") }, modifier = Modifier.height(32.dp).testTag("gantt-purchase-edit-${order.id}"), contentPadding = PaddingValues(3.dp)) { Text("Compra e itens", fontSize = 11.sp) }
            TextButton(onClick = { navigate("custo/MATERIAL/${order.id}") }, modifier = Modifier.height(32.dp).testTag("gantt-payments-${order.id}"), contentPadding = PaddingValues(3.dp)) { Text("Pagamentos", fontSize = 11.sp) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun GanttMaterialsScreen(project: Project, stageId: String, save: (Project) -> Unit,
    navigate: (String) -> Unit, back: () -> Unit) {
    val stage = project.stages.firstOrNull { it.id == stageId }
    if (stage == null) {
        ObraList { item { SheetCard { Detail("Etapa não encontrada.") } } }
        return
    }
    val orders = project.ganttPurchases(stage).sortedWith(compareBy(nullsLast()) { it.availabilityDate })
    val unlinked = project.purchases.filter { it.stageId == null }
    val balance = remember(project) { Balance(project) }
    var linking by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var openItems by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val scroll = rememberScrollState()
    val columns = listOf(CompactColumn("Valor", 88.dp, true), CompactColumn("Pago", 88.dp, true),
        CompactColumn("A pagar", 88.dp, true), CompactColumn("Entrega / recebimento", 156.dp), CompactColumn("Vencimento", 100.dp))
    LazyColumn(Modifier.fillMaxSize().testTag("materials-table-list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            Heading(stage.name, "Materiais, serviços, compras e entregas desta etapa")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { navigate("compra/nova/$stageId") }, modifier = Modifier.height(32.dp).testTag("gantt-new-purchase-$stageId")) { Text("Novo material/serviço") }
                TextButton(onClick = { linking = true }, modifier = Modifier.height(32.dp).testTag("gantt-link-purchase-$stageId")) { Text("Vincular compra existente") }
                TextButton(onClick = { navigate("agenda") }, modifier = Modifier.height(32.dp)) { Text("Agenda de entregas e pagamentos") }
                TextButton(onClick = back, modifier = Modifier.height(32.dp)) { Text("Voltar ao Gantt") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text("Material em roxo · Serviço em azul. Deslize as colunas para ver datas e valores.", fontSize = 11.sp, color = Muted)
        }
        if (orders.isEmpty()) item { SheetCard { Detail("Nenhum material ou serviço vinculado. Adicione um registro ou escolha uma compra existente.") } }
        if (orders.isNotEmpty()) stickyHeader { CompactTableHeader("Material / serviço", columns, scroll) }
        items(orders, key = Purchase::id) { order ->
            val paid = balance.paid(CostKind.MATERIAL, order.id)
            CompactTableRow("gantt-purchase-${order.id}", order.name,
                listOf(order.nature.label, order.supplier).filter(String::isNotBlank).joinToString(" · "), columns,
                listOf(order.forecast.costText(), paid.brl(), InstallmentBalance(order, paid).remaining.costText(),
                    "Prev.: ${order.deliveryExpected.dateOr()}\n${order.receivedPercent}% · Real: ${order.receivedDate.dateOr()}", project.purchaseNextDue(order).dateOr()),
                scroll, if (order.nature == CostNature.MATERIAL) MaterialRowTint else ServiceRowTint) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    TextButton(onClick = { navigate("entrega/${order.id}") }, modifier = Modifier.height(32.dp).testTag("gantt-delivery-edit-${order.id}"), contentPadding = PaddingValues(4.dp)) { Text("Entrega", fontSize = 11.sp) }
                    TextButton(onClick = { navigate("compra/${order.id}") }, modifier = Modifier.height(32.dp).testTag("gantt-purchase-edit-${order.id}"), contentPadding = PaddingValues(4.dp)) { Text("Compra", fontSize = 11.sp) }
                    TextButton(onClick = { navigate("custo/MATERIAL/${order.id}") }, modifier = Modifier.height(32.dp).testTag("gantt-payments-${order.id}"), contentPadding = PaddingValues(4.dp)) { Text("Pagamentos", fontSize = 11.sp) }
                    if (order.lines.isNotEmpty()) TextButton(onClick = { openItems = ArrayList(if (order.id in openItems) openItems - order.id else openItems + order.id) },
                        modifier = Modifier.height(32.dp).testTag("gantt-items-${order.id}"), contentPadding = PaddingValues(4.dp)) { Text("Itens (${order.lines.size})", fontSize = 11.sp) }
                }
                if (order.id in openItems) order.lines.forEach { line -> Text("${line.name} · ${line.quantity.quantityInput()} ${line.unit}", Modifier.padding(horizontal = 8.dp), fontSize = 12.sp) }
            }
        }
    }
    if (linking) AlertDialog(onDismissRequest = { linking = false }, title = { Text("Vincular compra à etapa") },
        text = {
            Column {
                Text("Escolha uma compra ainda sem etapa. Seus pagamentos e itens serão mantidos.")
                if (unlinked.isEmpty()) Text("Não há compras sem etapa para vincular.")
                LazyColumn(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.42f).dp)) {
                    items(unlinked, key = Purchase::id) { order ->
                        Column(Modifier.fillMaxWidth().clickable {
                            try { save(project.linkGanttPurchase(order.id, stageId)); linking = false; error = null }
                            catch (failure: Exception) { error = failure.message ?: "Não foi possível vincular a compra."; linking = false }
                        }.testTag("gantt-link-choice-${order.id}").padding(vertical = 12.dp)) {
                            Text(order.name, fontWeight = FontWeight.SemiBold)
                            Text(order.nature.label, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { linking = false }) { Text("Fechar") } })
}
