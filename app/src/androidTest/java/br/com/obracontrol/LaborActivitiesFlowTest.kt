package br.com.obracontrol

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

class LaborActivitiesFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val today = LocalDate.now()

    @Test fun batchTasksShareTheStageValueRecalculateWithItsBudgetAndKeepPaymentsLinkedOnce() {
        val store = ProjectStore(app.activity); val previous = store.load()
        val stage = Stage(name = "Bancada gourmet", budget = 100_001, progress = 40,
            plannedStart = today.minusDays(7), plannedEnd = today.plusDays(21), dueDate = today.plusDays(7))
        val project = Project(name = "Mão de obra · dados fictícios", stages = listOf(stage),
            payments = listOf(Payment(targetId = stage.id, amount = 25_000, date = today.minusDays(1), payer = "Pessoa A", method = "Pix")),
            scheduledPayments = buildPaymentSchedule(CostKind.LABOR, stage.id, 100_001, 1, today.plusDays(7), true))
        try {
            store.save(project); app.activityRule.scenario.recreate()
            openGantt()
            app.onNodeWithTag("gantt-labor-toggle-${stage.id}", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-labor-list-${stage.id}"))
            app.onNodeWithTag("gantt-labor-list-${stage.id}").performClick()
            app.onNodeWithTag("labor-batch-${stage.id}").performClick()
            app.onNodeWithText("Atividades (uma por linha)").performTextReplacement("Preparação\nMontagem\nAcabamento")
            saveForm()
            val added = store.load()
            val tasks = added.stages.single().activities
            assertEquals(3, tasks.size)
            assertTrue(tasks.all { it.cost == null })
            assertEquals(listOf(33_334L, 33_334L, 33_333L), added.stages.single().laborAllocation().rows.map { it.amount })
            assertEquals(project.payments, added.payments)
            assertEquals(project.scheduledPayments, added.scheduledPayments)
            assertEquals(Balance(project).total, Balance(added).total)
            assertEquals(40, added.stages.single().laborProgress)
            app.onNodeWithTag("labor-table-list").performScrollToNode(hasTestTag("labor-row-${tasks.first().id}"))
            app.onNodeWithTag("labor-row-${tasks.first().id}-value-0", useUnmergedTree = true).assertTextEquals(33_334L.brl())
            app.onNodeWithTag("labor-table-list").performScrollToIndex(0)
            app.onNodeWithTag("labor-stage-budget-${stage.id}").performClick()
            app.onNodeWithText("Valor da etapa (R$)").performScrollTo().performTextReplacement("1200,00")
            saveForm()
            assertEquals(listOf(40_000L, 40_000L, 40_000L), store.load().stages.single().laborAllocation().rows.map { it.amount })
            app.onNodeWithTag("labor-table-list").performScrollToNode(hasTestTag("labor-edit-${tasks.first().id}"))
            app.onNodeWithTag("labor-edit-${tasks.first().id}").performClick()
            app.onNodeWithText("Valor próprio da atividade (R$)").performScrollTo().performTextReplacement("200,00")
            app.onNodeWithText("Atividade concluída").performScrollTo()
                .performSemanticsAction(SemanticsActions.OnClick) { it() }
                .assertIsOn()
            saveForm()
            val saved = store.load()
            assertEquals(listOf(20_000L, 50_000L, 50_000L), saved.stages.single().laborAllocation().rows.map { it.amount })
            assertEquals(50, saved.stages.single().laborProgress)
            assertEquals(project.payments, saved.payments)
            assertEquals(project.scheduledPayments, saved.scheduledPayments)
            assertEquals(120_000L, Balance(saved).laborForecast)
            assertEquals(95_000L, Balance(saved).laborToPay)
            assertEquals(tasks.map { it.id }, saved.stages.single().activities.map { it.id })
            orient(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            app.onNodeWithTag("labor-table-list").performScrollToIndex(1)
            screenshot("Mao-Obra-Tabela-2.11.0.png")
            orient(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            app.onNodeWithText("‹ Voltar").performClick()
            app.onNodeWithTag("full-screen-chart").assertIsDisplayed()
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            app.onNodeWithTag("gantt-general-${stage.id}", useUnmergedTree = true).assertTextEquals("50%")
            app.onNodeWithTag("gantt-activity-${stage.id}-${tasks.first().id}").assert(hasContentDescription("100%", substring = true))
            screenshot("Gantt-Mao-Obra-2.11.0.png", "full-screen-chart")
            app.activityRule.scenario.recreate()
            app.onNodeWithTag("full-screen-chart").assertIsDisplayed()
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-activity-${stage.id}-${tasks.last().id}"))
            app.onNodeWithTag("gantt-activity-${stage.id}-${tasks.last().id}").assertExists()
            assertEquals(saved, store.load())
            val backup = PortableBackup(DocumentFiles(app.activity))
            val bytes = ByteArrayOutputStream(); backup.write(bytes, saved)
            assertEquals(saved, backup.read(ByteArrayInputStream(bytes.toByteArray())))
            File(folder(), "Relatorio-Atividades-2.11.0-Exemplo.pdf").outputStream().use { FullReport.write(it, saved, today) }
        } catch (failure: Throwable) { captureFailure(); throw failure }
        finally {
            app.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            store.save(previous)
        }
    }

    @Test fun borderlessMaterialTableKeepsItsValuesAndReceiptPurchaseAndPaymentActions() {
        val store = ProjectStore(app.activity); val previous = store.load()
        val stage = Stage(name = "Acabamentos", budget = 90_000, plannedStart = today.minusDays(5), plannedEnd = today.plusDays(21))
        val orders = listOf("Pedra São Gabriel", "Fabricação da pia", "Revestimento", "Rejunte", "Instalação do vidro", "Fixadores").mapIndexed { i, name ->
            Purchase(name = name, stageId = stage.id, total = (i + 1) * 10_000L, supplier = "Fornecedor de exemplo",
                nature = if (i == 1 || i == 4) CostNature.SERVICE else CostNature.MATERIAL,
                deliveryExpected = today.plusDays(i + 1L), dueDate = today.plusDays(i + 8L))
        }
        val project = Project(name = "Tabela compacta · dados fictícios", stages = listOf(stage), purchases = orders,
            payments = listOf(Payment(kind = CostKind.MATERIAL, targetId = orders.first().id, amount = 5_000, date = today)))
        try {
            store.save(project); app.activityRule.scenario.recreate()
            openGantt()
            app.onNodeWithTag("gantt-materials-toggle-${stage.id}", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-material-list-${stage.id}"))
            app.onNodeWithTag("gantt-material-list-${stage.id}").performClick()
            app.onNodeWithTag("gantt-purchase-${orders.first().id}-value-0", useUnmergedTree = true).assertTextEquals(10_000L.brl())
            app.onNodeWithTag("gantt-purchase-${orders.first().id}-value-1", useUnmergedTree = true).assertTextEquals(5_000L.brl())
            app.onNodeWithTag("gantt-purchase-${orders.first().id}-value-2", useUnmergedTree = true).assertTextEquals(5_000L.brl())
            screenshot("Materiais-Tabela-2.11.0.png")
            app.onNodeWithTag("gantt-delivery-edit-${orders.first().id}").performScrollTo().performClick()
            app.onNodeWithText("Entrega e recebimento").assertIsDisplayed()
            app.onNodeWithText("‹ Voltar").performClick()
            app.onNodeWithTag("gantt-payments-${orders.first().id}").performScrollTo().performClick()
            app.onNodeWithText("Detalhes do custo").assertIsDisplayed()
            assertEquals(project, store.load())
        } catch (failure: Throwable) { captureFailure(); throw failure }
        finally { store.save(previous) }
    }

    private fun openGantt() {
        tab("Etapas"); tab("Gantt")
        app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick()
    }
    private fun tab(label: String) = app.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        .performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun saveForm() {
        app.activity.runOnUiThread { app.activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(app.activity.window.decorView.windowToken, 0) }
        app.waitForIdle()
        app.onNodeWithText("Salvar").performSemanticsAction(SemanticsActions.OnClick) { it() }
        app.waitForIdle()
    }
    private fun orient(request: Int, expected: Int) {
        app.activityRule.scenario.onActivity { it.requestedOrientation = request }
        app.waitUntil(10_000) { app.activity.resources.configuration.orientation == expected }; app.waitForIdle()
    }
    private fun folder() = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
    private fun screenshot(name: String, tag: String? = null) {
        val bitmap = (if (tag == null) app.onRoot() else app.onNodeWithTag(tag)).captureToImage().asAndroidBitmap()
        File(folder(), name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun captureFailure() {
        runCatching { screenshot("atividades-falha.png") }
        File(folder(), "atividades-falha.txt").writeText(runCatching { app.onRoot(useUnmergedTree = true).printToString() }.getOrDefault("Sem árvore"))
    }
}
