package br.com.obracontrol

import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate

class CompactReportFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val day = LocalDate.now()
    @Test fun compactReportUsesFewerPagesAndPreservesAllFinancialAndScheduleRecords() {
        val stages = (0 until 8).map { index -> Stage(id = "s$index", name = "ETAPA-${index + 1}", budget = 120_000 + index * 1_000L,
            plannedStart = day.plusWeeks(index.toLong()), plannedEnd = day.plusWeeks(index.toLong()).plusDays(3),
            predecessorStageIds = if (index == 0) emptyList() else listOf("s${index - 1}"),
            activities = listOf(LaborActivity(id = "a$index", name = "ATIVIDADE-${index + 1}",
                plannedStart = day.plusWeeks(index.toLong()), plannedEnd = day.plusWeeks(index.toLong()).plusDays(2)))) }
        val purchases = (0 until 12).map { index -> Purchase(id = "p$index", name = "COMPRA-REFERENCIA-${index + 1}",
            supplier = "Fornecedor ${index + 1}", stageId = "s${index % 8}", total = 30_000 + index * 1_000L,
            nature = if (index % 3 == 0) CostNature.SERVICE else CostNature.MATERIAL,
            payer = "Pessoa ${index % 2 + 1}", method = if (index % 2 == 0) "Pix" else "Cartão",
            deliveryExpected = day.plusWeeks(index.toLong()), dueDate = day.plusWeeks(index.toLong()).plusDays(3),
            lines = listOf(PurchaseLine(name = "ITEM-${index + 1}", quantity = BigDecimal.ONE, unit = "un", unitPrice = 30_000 + index * 1_000L))) }
        val plans = purchases.flatMapIndexed { index, p -> buildPaymentSchedule(CostKind.MATERIAL, p.id, p.total!!, 3, day.plusWeeks(index.toLong()), true) }
        val payments = purchases.mapIndexed { index, p -> Payment(id = "pay$index", kind = CostKind.MATERIAL, targetId = p.id, amount = 5_000,
            date = day.plusDays(index.toLong()), payer = p.payer, method = p.method, receipt = "COMPROVANTE-${index + 1}",
            notes = "OBSERVACAO-PAGAMENTO-${index + 1}") }
        val project = Project(name = "Comparação de relatórios · dados fictícios", start = day, stages = stages, purchases = purchases, payments = payments,
            scheduledPayments = plans, issues = listOf(Issue(title = "OBSERVACAO-EXTENSA", action = "INICIO-OBSERVACAO " +
                List(120) { "Conferir o material recebido e a execução antes da próxima medição." }.joinToString(" ") + " FIM-OBSERVACAO")),
            diaryEntries = listOf(DiaryEntry(date = day, title = "DIARIO-REFERENCIA", activities = "ATIVIDADE-DO-DIARIO")))
        project.validate(); val before = ProjectCodec.encode(project)
        val compact = export(project, ReportLayout.COMPACT, "Relatorio-Compacto-Exemplo-2.15.0.pdf")
        val full = export(project, ReportLayout.FULL, "Relatorio-Completo-Comparacao-2.15.0.pdf")
        assertTrue("Compacto ${compact.size} páginas; completo ${full.size}", compact.size <= full.size * 0.8)
        if (Build.VERSION.SDK_INT >= 35) {
            val text = compact.joinToString(" ").replace(Regex("\\s+"), " ")
            stages.forEach { assertTrue(it.name, text.contains(it.name)); assertTrue(it.activities.single().name, text.contains(it.activities.single().name)) }
            purchases.forEach { assertTrue(it.name, text.contains(it.name)); assertTrue(it.lines.single().name, text.contains(it.lines.single().name)) }
            plans.forEach { assertTrue(it.date.dateText(), text.contains(it.date.dateText())); assertTrue(it.amount.brl(), text.contains(it.amount.brl())) }
            payments.forEach { assertTrue(it.receipt, text.contains(it.receipt)); assertTrue(it.notes, text.contains(it.notes)) }
            listOf("CAMINHO CRÍTICO", "CALENDÁRIO DE DESEMBOLSOS", "PRESTAÇÃO DE CONTAS", "QUEM PAGOU", "COMO FOI PAGO", "INICIO-OBSERVACAO", "FIM-OBSERVACAO", "DIARIO-REFERENCIA")
                .forEach { assertTrue(it, text.contains(it)) }
            compact.forEachIndexed { index, page -> assertTrue("Rodapé ${index + 1}", page.filterNot(Char::isWhitespace).contains("Página${index + 1}")) }
        }
        File(folder(), "Comparacao-Relatorios-2.15.0.txt").writeText("Compacto: ${compact.size} páginas\nCompleto: ${full.size} páginas\n")
        assertEquals(before, ProjectCodec.encode(project))
    }
    private fun export(project: Project, layout: ReportLayout, name: String): List<String> {
        val file = File(folder(), name); file.outputStream().use { FullReport.write(it, project, day, layout) }
        return PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            (0 until pdf.pageCount).map { index -> pdf.openPage(index).use { page ->
                assertEquals(842, page.width); assertEquals(595, page.height)
                if (Build.VERSION.SDK_INT >= 35) page.textContents.joinToString(" ") { it.text } else ""
            } }
        }
    }
    private fun folder() = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
}
