package br.com.obracontrol

import androidx.compose.foundation.clickable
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GanttPurchaseCard(project: Project, balance: Balance, order: Purchase, navigate: (String) -> Unit) {
    val paid = balance.paid(CostKind.MATERIAL, order.id)
    SheetCard(Modifier.testTag("gantt-purchase-${order.id}")) {
        Heading(order.name, order.nature.label + order.supplier.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty())
        Detail("Previsão: ${order.deliveryExpected.dateOr()} · ${if (order.nature == CostNature.SERVICE) "Concluído em" else "Recebido em"}: ${order.receivedDate.dateOr()}")
        Detail("${if (order.nature == CostNature.SERVICE) "Conclusão" else "Recebimento"}: ${stagePercent(order.receivedPercent.toDouble())}")
        LedgerLine("Pago efetivo", paid.brl())
        LedgerLine("A pagar", InstallmentBalance(order, paid).remaining.costText())
        Detail("Próximo vencimento: ${project.purchaseNextDue(order).dateOr()}")
        if (order.lines.isNotEmpty()) {
            Text("Itens desta compra", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
            order.lines.forEach { line ->
                Text("${line.name}" + line.quantity?.stripTrailingZeros()?.toPlainString()?.let { " · $it ${line.unit}" }.orEmpty(),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { navigate("entrega/${order.id}") }, modifier = Modifier.testTag("gantt-delivery-edit-${order.id}")) { Text("Editar entrega") }
            TextButton(onClick = { navigate("compra/${order.id}") }, modifier = Modifier.testTag("gantt-purchase-edit-${order.id}")) { Text("Compra e itens") }
            TextButton(onClick = { navigate("custo/MATERIAL/${order.id}") }, modifier = Modifier.testTag("gantt-payments-${order.id}")) { Text("Pagamentos") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GanttMaterialsScreen(project: Project, stageId: String, save: (Project) -> Unit,
    navigate: (String) -> Unit, back: () -> Unit) {
    val stage = project.stages.firstOrNull { it.id == stageId }
    if (stage == null) {
        ObraList { item { SheetCard { Detail("Etapa não encontrada.") } } }
        return
    }
    val orders = project.purchases.filter { it.stageId == stageId }
    val unlinked = project.purchases.filter { it.stageId == null }
    val balance = remember(project) { Balance(project) }
    var linking by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    ObraList {
        item {
            Heading(stage.name, "Materiais, serviços, compras e entregas desta etapa")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { navigate("compra/nova/$stageId") }, modifier = Modifier.testTag("gantt-new-purchase-$stageId")) { Text("Novo material/serviço") }
                TextButton(onClick = { linking = true }, modifier = Modifier.testTag("gantt-link-purchase-$stageId")) { Text("Vincular compra existente") }
                TextButton(onClick = { navigate("agenda") }) { Text("Agenda de entregas e pagamentos") }
                TextButton(onClick = back) { Text("Voltar ao Gantt") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        if (orders.isEmpty()) item { SheetCard { Detail("Nenhum material ou serviço vinculado. Adicione um registro ou escolha uma compra existente.") } }
        items(orders, key = Purchase::id) { order -> GanttPurchaseCard(project, balance, order, navigate) }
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
