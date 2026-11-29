package br.com.obracontrol

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import java.time.LocalDate

@Composable
internal fun PurchaseDeliveryEditor(project: Project, id: String, save: (Project) -> Unit,
    navigate: (String) -> Unit, back: () -> Unit) {
    val order = project.purchases.firstOrNull { it.id == id }
    if (order == null) {
        ObraList { item { SheetCard { Detail("Compra não encontrada."); TextButton(onClick = back) { Text("Voltar") } } } }
        return
    }
    val service = order.nature == CostNature.SERVICE
    var expected by rememberSaveable(id) { mutableStateOf(order.deliveryExpected.dateText()) }
    var received by rememberSaveable(id) { mutableStateOf(order.receivedDate.dateText()) }
    var progress by rememberSaveable(id) { mutableStateOf(order.receivedPercent.toString()) }
    val total = remember(project) { Balance(project) }
    val targetOptions = remember(project) { project.deliveryTargetOptions().associateBy { it.key } }
    var targetKeys by rememberSaveable(id) { mutableStateOf(ArrayList(project.deliveryLaborTargets(id).map { it.key })) }
    fun persist() {
        val percent = progress.toIntOrNull() ?: throw IllegalArgumentException("Informe o recebimento de 0 a 100%.")
        val targets = targetKeys.map { key ->
            val option = requireNotNull(targetOptions[key]) { "Vínculo de mão de obra indisponível." }
            DeliveryLaborTarget(requireNotNull(option.stageId), option.previousActivity?.activityId)
        }
        save(project.applyPurchaseDelivery(PurchaseDeliveryChange(id, parseDate(expected), parseDate(received), percent))
            .linkDeliveryToLabor(id, targets))
    }
    Form(save = { persist(); back() }) {
        Heading(order.name, order.nature.label)
        Detail("Etapa: ${project.stages.firstOrNull { it.id == order.stageId }?.name ?: "Sem vínculo"}")
        if (order.supplier.isNotBlank()) Detail(order.supplier)
        DeliveryLaborFields(project, targetKeys) { targetKeys = ArrayList(it) }
        HorizontalDivider()
        CalendarField(if (service) "Conclusão prevista" else "Entrega prevista", expected, { expected = it })
        Check(if (service) "Serviço concluído integralmente" else "Recebido integralmente",
            received.isNotBlank() || progress.toIntOrNull() == 100) { complete ->
            progress = if (complete) "100" else "0"
            received = if (complete) received.ifBlank { LocalDate.now().dateText() } else ""
        }
        CalendarField(if (service) "Serviço concluído em" else "Recebido em", received, {
            received = it
            if (it.isNotBlank()) progress = "100"
        })
        Field(if (service) "Serviço concluído (%)" else "Material recebido (%)", progress, {
            progress = it
            if (it.toIntOrNull()?.let { value -> value in 0..99 } == true) received = ""
        }, KeyboardType.Number)
        Detail("Use o percentual para entregas parciais. A data efetiva confirma 100%. A previsão e o recebimento atualizam esta compra, a agenda de entregas e o Gantt.")
        HorizontalDivider()
        LedgerLine("Valor da compra", order.forecast.costText())
        LedgerLine("Pago efetivo", total.paid(CostKind.MATERIAL, id).brl())
        LedgerLine("A pagar", InstallmentBalance(order, total.paid(CostKind.MATERIAL, id)).remaining.costText())
        LedgerLine("Próximo vencimento", project.purchaseNextDue(order).dateOr())
        Detail("Os pagamentos e as parcelas continuam vinculados a esta compra, com seus próprios vencimentos.")
        OutlinedButton(onClick = { submit { persist(); navigate("custo/MATERIAL/$id") } },
            modifier = Modifier.fillMaxWidth().testTag("delivery-payments-$id")) { Text("Salvar e abrir pagamentos") }
        TextButton(onClick = { submit { persist(); navigate("compra/$id") } },
            modifier = Modifier.testTag("delivery-purchase-$id")) { Text("Salvar e editar compra e itens") }
        if (order.lines.isNotEmpty()) {
            HorizontalDivider()
            Heading("Itens da compra", "O recebimento e as entregas parciais são registrados nesta compra.")
            order.lines.forEach { line ->
                Text(line.name)
                Detail(listOfNotNull(line.quantity?.stripTrailingZeros()?.toPlainString(), line.unit.takeIf(String::isNotBlank))
                    .joinToString(" ").ifBlank { "Quantidade não informada" })
            }
        }
    }
}
