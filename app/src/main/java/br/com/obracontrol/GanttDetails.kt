package br.com.obracontrol

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun GanttHelp(close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("Como ler o Gantt") },
        text = {
            Column(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.55f).dp)
                .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("São três barras por etapa: preta e fina, com pontas para baixo, para o total acumulado; roxo para materiais e serviços, seguido do verde para mão de obra. A parte sólida corresponde ao percentual concluído; o restante fica em cor suave.")
                Text("Caminho crítico destaca em vermelho os itens sem folga e os vínculos que controlam o término calculado. A consulta mostra a folga e as datas; dados ausentes tornam o resultado parcial. As atividades ficam ordenadas pela data prevista, com datas a definir no final.")
                Text("O total combina mão de obra e materiais/serviços com os pesos da etapa (padrão 50% / 50%). Materiais usam o recebimento informado; serviços usam a conclusão registrada na compra. Pagar não aumenta o avanço físico.")
                Text("Materiais e serviços aparecem antes da mão de obra. Cada grupo abre logo abaixo da própria linha: materiais/serviços abaixo da barra roxa e mão de obra abaixo da verde. As linhas de detalhe usam colunas; deslize seus valores para consultar início, término e atividades anteriores.")
                Text("Vínculos entre etapas e atividades são término → início. Edite a etapa para selecionar suas etapas anteriores. Edite a atividade e escolha suas anteriores, inclusive de outras etapas. A próxima previsão respeita o dia seguinte ao término da anterior, preservando duração e um início próprio mais tarde. As setas aparecem quando as duas atividades estão abertas e visíveis. A lista de mão de obra, a agenda e o relatório usam essas previsões.")
                Text("Em Vínculos de início, escolha Material, Serviço ou Mão de obra, filtre a etapa e busque pelo nome. Marque os itens e aplique os vínculos. Também é possível abrir a entrega e usar Vincular mão de obra para escolher a etapa inteira ou atividades específicas. O início respeita a última entrega necessária; o recebimento real substitui a previsão. Sem data de uma entrega necessária, a previsão fica a definir.")
                Text("Abra mão de obra e materiais para ver as setas entrega/início: roxa tracejada para previsão e verde para recebimento confirmado. As barras de mão de obra usam os prazos calculados quando existem essas entregas. A linha vertical identifica hoje. Sem vencimento da mão de obra informado, a estimativa do saldo acompanha o novo fim previsto. Pagamentos e parcelas mantêm suas datas informadas.")
                Text("A escala automática compacta as semanas. Ao escolher Dias, as colunas se ampliam para detalhar as datas. Trocar a escala restaura o ajuste automático.")
                Text("Ajustar mostra o período completo. Use − e + para ampliar; Ir para hoje centraliza a data atual. Deslize as barras para percorrer o período.")
                Text("Toque nas barras para consultar datas, materiais e pagamentos. Toque no nome da etapa para editar. Semanas do Gantt seguem o calendário ISO; o calendário financeiro fecha na sexta-feira.")
                Text("Toque em + Mat./serv. ou na barra roxa para abrir as entregas de cada compra na linha do tempo. Losango vazio: previsão. Losango verde: recebimento registrado. A lista permite editar entrega, abrir a compra e consultar pagamentos e parcelas.")
            }
        }, confirmButton = { TextButton(onClick = close) { Text("Entendi") } })
}

@Composable
internal fun GanttStageDetails(project: Project, row: GanttRow, progress: StageProgress, today: java.time.LocalDate,
    close: () -> Unit, edit: () -> Unit, navigate: (String) -> Unit, showMaterials: () -> Unit, showLabor: () -> Unit) {
    val balance = remember(project) { Balance(project) }
    AlertDialog(onDismissRequest = close, modifier = Modifier.testTag("gantt-details"),
        title = { Text(row.stage.name, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.55f).dp)
                .verticalScroll(rememberScrollState()).testTag("gantt-details-body"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Prazo total", fontWeight = FontWeight.Bold, color = Blue)
                Text(row.totalPeriod?.dates() ?: UNDEFINED)
                Text(row.durationText(today))
                TextButton(onClick = { navigate("vinculos/${row.stage.id}") }, modifier = Modifier.testTag("gantt-details-links-${row.stage.id}")) { Text("Vincular materiais e mão de obra") }
                Text("Materiais e serviços", fontWeight = FontWeight.Bold, color = MaterialArrival)
                if (row.deliveries.isEmpty()) Text("Nenhum material ou serviço vinculado a esta etapa.")
                TextButton(onClick = { navigate("materiais-etapa/${row.stage.id}") }, modifier = Modifier.testTag("gantt-details-material-list-${row.stage.id}")) { Text("Lista, adicionar e vincular") }
                TextButton(onClick = showMaterials, modifier = Modifier.testTag("gantt-show-deliveries-${row.stage.id}")) { Text("Ver materiais no Gantt") }
                project.ganttPurchases(row.stage).forEach { order ->
                    GanttPurchaseCard(project, balance, order, navigate)
                }
                HorizontalDivider()
                Text("Mão de obra", fontWeight = FontWeight.Bold, color = Green)
                TextButton(onClick = { navigate("mao-obra/${row.stage.id}") }, modifier = Modifier.testTag("gantt-details-labor-list-${row.stage.id}")) { Text("Atividades de mão de obra") }
                TextButton(onClick = showLabor) { Text("Ver atividades no Gantt") }
                row.stage.laborAllocation().rows.forEach { allocation ->
                    Text("${allocation.activity.name} · ${allocation.amount.costText()} · ${allocation.activity.progress}%${if (allocation.automatic) " · Rateado" else ""}", style = MaterialTheme.typography.bodySmall)
                }
                Text("Prevista: ${row.plannedDates}")
                Text("Realizada: ${row.actualDates}")
                Text("Fim previsto: ${row.planned?.end.dateOr()}")
                if (row.stage.requiredPurchaseIds.isNotEmpty()) Text(project.materialAvailability(row.stage).text, color = MaterialArrival)
                Text("Fim real: ${row.stage.actualEnd.dateOr()}")
                Text("Avanço", fontWeight = FontWeight.Bold)
                Text("Materiais e serviços ${progress.materialsText} · Mão de obra ${stagePercent(progress.execution.toDouble())} · Total ${progress.generalText}")
                Text(progress.weightsText)
                HorizontalDivider()
                Text("Mão de obra: ${row.stage.budget.costText()}", fontWeight = FontWeight.Bold)
                Text("Pagamentos de mão de obra", fontWeight = FontWeight.Bold)
                if (row.spend.isEmpty()) Text("Nenhum pagamento ou vencimento cadastrado.")
                row.spend.forEach { Text("${it.status.label} · ${it.amount.costText()} · ${it.date.dateOr()}") }
            }
        }, confirmButton = { TextButton(onClick = edit, modifier = Modifier.testTag("gantt-details-edit")) { Text("Editar etapa") } },
        dismissButton = { TextButton(onClick = close, modifier = Modifier.testTag("gantt-details-close")) { Text("Fechar") } })
}
