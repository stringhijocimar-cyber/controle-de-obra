package br.com.obracontrol

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate

class GanttMaterialsFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val today = LocalDate.now()
    private fun example(): Project {
        val stage = Stage(name = "Bancada gourmet", progress = 40, budget = 100_000,
            plannedStart = today.minusDays(7), plannedEnd = today.plusDays(21))
        val stone = Purchase(name = "Pedra São Gabriel", stageId = stage.id, total = 120_000,
            supplier = "Marmoraria de exemplo", deliveryExpected = today.plusDays(7), receivedProgress = 20,
            dueDate = today.plusDays(10), installmentCount = 2,
            lines = listOf(PurchaseLine(name = "Tampo da pia", quantity = BigDecimal.ONE, unit = "un", unitPrice = 120_000)))
        val service = Purchase(name = "Fabricação externa", nature = CostNature.SERVICE, stageId = stage.id,
            total = 80_000, deliveryExpected = today.plusDays(14), dueDate = today.plusDays(15))
        val other = Purchase(name = "Fixadores", total = 30_000)
        return Project(name = "Materiais no Gantt · dados fictícios", stages = listOf(stage), purchases = listOf(stone, service, other),
            scheduledPayments = buildPaymentSchedule(CostKind.MATERIAL, stone.id, 120_000, 2, today.plusDays(10), true),
            payments = listOf(Payment(kind = CostKind.MATERIAL, targetId = stone.id, amount = 20_000, date = today.minusDays(1), payer = "Pessoa A", method = "Pix"),
                Payment(kind = CostKind.MATERIAL, targetId = other.id, amount = 10_000, date = today.minusDays(1))))
    }

    @Test fun expandDeliveryEditAndPaymentEditUseTheSameRecordsAndReturnToTheExpandedGantt() {
        val store = ProjectStore(app.activity); val previous = store.load(); val project = example()
        val stage = project.stages.single(); val stone = project.purchases.first()
        try {
            store.save(project); app.activityRule.scenario.recreate()
            openGantt()
            app.onNodeWithTag("gantt-material-lane-${stage.id}").performSemanticsAction(SemanticsActions.OnClick) { it() }
            ganttScroll("gantt-delivery-${stone.id}")
            app.onNodeWithTag("gantt-delivery-${stone.id}").assert(hasContentDescription("${stone.name} · Previsão ${stone.deliveryExpected.dateText()}", substring = true))
            app.onNodeWithTag("gantt-delivery-${stone.id}").performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithText("Entrega e recebimento").assertIsDisplayed()
            selectToday("Entrega prevista")
            app.onNodeWithText("Recebido integralmente").performScrollTo().performClick()
            saveForm()
            app.onNodeWithTag("full-screen-chart").assertIsDisplayed()
            val received = store.load()
            val updated = received.purchases.single { it.id == stone.id }
            assertEquals(today, updated.deliveryExpected); assertEquals(today, updated.receivedDate)
            assertEquals(100, updated.receivedPercent)
            assertEquals(project.payments, received.payments)
            assertEquals(project.scheduledPayments, received.scheduledPayments)
            assertEquals(project.purchases.size, received.purchases.size)
            assertEquals(stone.lines, updated.lines)
            assertTrue(WorkAgenda(received, Balance(received), today).entries.none { it.kind == AgendaKind.DELIVERY && it.targetId == stone.id })
            assertEquals(CostPaymentCalendar(project).entries, CostPaymentCalendar(received).entries)
            ganttScroll("gantt-delivery-${stone.id}")
            app.onNodeWithTag("gantt-delivery-${stone.id}").assert(hasContentDescription("Recebimento ${today.dateText()} · 100%", substring = true))
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            app.onNodeWithTag("gantt-general-${stage.id}", useUnmergedTree = true).assertTextEquals("50%")
            screenshot("Gantt-Materiais-2.10.0.png", "full-screen-chart")
            app.onNodeWithTag("gantt-bars-${stage.id}", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithTag("gantt-payments-${stone.id}").performScrollTo().performClick()
            app.onNodeWithText("Detalhes do custo").assertIsDisplayed()
            app.onNode(hasScrollAction()).performScrollToNode(hasText("Editar pagamento"))
            app.onNodeWithText("Editar pagamento").performClick()
            app.onNodeWithText("Valor pago (R$)").performScrollTo().performTextReplacement("250,00")
            saveForm()
            val paid = store.load()
            assertEquals(project.payments.size, paid.payments.size)
            assertEquals(project.payments.first().id, paid.payments.first().id)
            assertEquals(25_000L, Balance(paid).paid(CostKind.MATERIAL, stone.id))
            assertEquals(95_000L, Balance(paid).materialOutstanding(paid.purchases.first()))
            assertEquals(received.purchases, paid.purchases)
            assertEquals(project.scheduledPayments, paid.scheduledPayments)
            app.onNodeWithText("‹ Voltar").performClick()
            app.onNodeWithTag("gantt-details").assertIsDisplayed()
            app.onNodeWithTag("gantt-details-material-list-${stage.id}").performScrollTo().performClick()
            app.onNodeWithTag("gantt-purchase-${stone.id}").assertExists()
            screenshot("Materiais-Detalhes-2.10.0.png")
            app.onNodeWithText("Voltar ao Gantt").performScrollTo().performClick()
            app.onNodeWithTag("full-screen-chart").assertIsDisplayed()
            ganttScroll("gantt-delivery-${stone.id}")
            assertEquals(paid, ProjectCodec.decode(ProjectCodec.encode(paid)))
            val report = File(folder(), "Relatorio-Materiais-2.10.0-Exemplo.pdf")
            report.outputStream().use { FullReport.write(it, paid, today) }
            if (Build.VERSION.SDK_INT >= 35) PdfRenderer(ParcelFileDescriptor.open(report, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
                val text = (0 until pdf.pageCount).joinToString(" ") { index -> pdf.openPage(index).use { p -> p.textContents.joinToString(" ") { it.text } } }
                    .filterNot { it.isWhitespace() }
                listOf(stone.name, "Tampo da pia", "Geral da etapa: 50%", "CALENDÁRIO DE DESEMBOLSOS", "250,00")
                    .forEach { assertTrue(it, text.contains(it.filterNot { c -> c.isWhitespace() })) }
            }
        } catch (failure: Throwable) { captureFailure(); throw failure }
        finally { store.save(previous) }
    }

    @Test fun existingPurchaseCanBeLinkedAndNewPurchaseIsCreatedWithTheStageWithoutDuplicatePayments() {
        val store = ProjectStore(app.activity); val previous = store.load()
        val original = example(); val project = original.copy(purchases = original.purchases.map { it.copy(stageId = null) })
        val stage = project.stages.single(); val stone = project.purchases.first()
        try {
            store.save(project); app.activityRule.scenario.recreate()
            openGantt()
            app.onNodeWithTag("gantt-materials-toggle-${stage.id}", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }
            ganttScroll("gantt-material-list-${stage.id}")
            app.onNodeWithTag("gantt-material-list-${stage.id}").performClick()
            app.onNodeWithTag("gantt-link-purchase-${stage.id}").performClick()
            app.onNodeWithTag("gantt-link-choice-${stone.id}").performClick()
            assertEquals(project.purchases.size, store.load().purchases.size)
            assertEquals(stage.id, store.load().purchases.first().stageId)
            assertEquals(project.payments, store.load().payments)
            assertEquals(project.scheduledPayments, store.load().scheduledPayments)
            app.onNodeWithTag("gantt-new-purchase-${stage.id}").performClick()
            app.onNodeWithText("Nome da compra ou serviço").performTextReplacement("Rejunte de teste")
            app.onNodeWithText("Total do documento ou da cotação (R$)").performScrollTo().performTextReplacement("150,00")
            saveForm()
            val saved = store.load()
            val added = saved.purchases.single { it.name == "Rejunte de teste" }
            assertEquals(stage.id, added.stageId)
            assertEquals(project.purchases.size + 1, saved.purchases.size)
            assertEquals(project.payments, saved.payments)
            assertEquals(project.scheduledPayments, saved.scheduledPayments)
            app.onNodeWithText("Voltar ao Gantt").performScrollTo().performClick()
            ganttScroll("gantt-delivery-${added.id}")
            app.onNodeWithTag("gantt-delivery-${added.id}").assertExists()
            app.activityRule.scenario.recreate()
            app.onNodeWithTag("full-screen-chart").assertIsDisplayed()
            ganttScroll("gantt-delivery-${added.id}")
            app.onNodeWithTag("gantt-delivery-${added.id}").assertExists()
            assertEquals(saved, store.load())
            assertEquals(saved, ProjectCodec.decode(ProjectCodec.encode(saved)))
        } catch (failure: Throwable) { captureFailure(); throw failure }
        finally { store.save(previous) }
    }

    private fun openGantt() {
        tab("Etapas"); tab("Gantt")
        app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick()
    }
    private fun tab(label: String) = app.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        .performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun ganttScroll(tag: String) = app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag(tag))
    private fun selectToday(label: String) {
        app.onNodeWithText(label).performScrollTo().performClick()
        app.onNodeWithText("Hoje").performClick(); app.onNodeWithText("Aplicar").performClick()
    }
    private fun saveForm() {
        app.activity.runOnUiThread { app.activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(app.activity.window.decorView.windowToken, 0) }
        app.waitForIdle()
        app.onNodeWithText("Salvar").performSemanticsAction(SemanticsActions.OnClick) { it() }
        app.waitForIdle()
    }
    private fun folder() = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
    private fun screenshot(name: String, tag: String? = null) {
        val bitmap = (if (tag == null) app.onRoot() else app.onNodeWithTag(tag)).captureToImage().asAndroidBitmap()
        File(folder(), name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun captureFailure() {
        runCatching { screenshot("gantt-materiais-falha.png") }
        File(folder(), "gantt-materiais-falha.txt").writeText(runCatching { app.onRoot(useUnmergedTree = true).printToString() }.getOrDefault("Sem árvore"))
    }
}
