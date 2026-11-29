package br.com.obracontrol

import android.graphics.Bitmap
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate

class FinancialTablesTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test
    fun footerTotalsFollowTheirTableAndUnknownCostsStayPartial() {
        val store = ProjectStore(app.activity)
        val previous = store.load()
        val known = Purchase(name = "Compra com valor", total = 10_000)
        val unknown = Purchase(name = "Compra a cotar")
        val stage = Stage(name = "Etapa prevista", budget = 20_000)
        val project = Project(laborBudget = 500_000, stages = listOf(stage), purchases = listOf(known, unknown),
            payments = listOf(Payment(kind = CostKind.MATERIAL, targetId = known.id, amount = 4_000),
                Payment(kind = CostKind.MATERIAL, targetId = unknown.id, amount = 2_000)))
        try {
            store.save(project)
            app.activityRule.scenario.recreate()
            app.onNode(hasText("Compras") and hasClickAction()).performClick()
            app.onNodeWithTag("table-total-0").assertIsDisplayed().assertTextEquals(10_000L.brl())
            app.onNodeWithTag("table-total-1").assertTextEquals(6_000L.brl())
            app.onNodeWithTag("table-total-2").assertTextEquals(6_000L.brl())
            app.onNodeWithTag("table-partial-total").assertIsDisplayed()
            app.onNodeWithTag("table-values-${known.id}", useUnmergedTree = true).performTouchInput { swipeLeft() }
            app.onNodeWithTag("table-total-0").assertIsDisplayed().assertTextEquals(10_000L.brl())

            app.onNodeWithText("Etapas").performClick()
            app.onNodeWithTag("table-total-0").assertTextEquals(20_000L.brl())
            app.onNodeWithTag("table-total-2").assertTextEquals(20_000L.brl())
            app.onNodeWithTag("table-partial-total").assertDoesNotExist()
            app.onNode(hasText("Pagamentos") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithTag("table-total-0").assertTextEquals(6_000L.brl())
            app.onNodeWithTag("table-total-1").assertDoesNotExist()

            store.save(Project())
            app.activityRule.scenario.recreate()
            app.onNode(hasText("Pagamentos") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithTag("table-total-0").performScrollTo().assertIsDisplayed().assertTextEquals(0L.brl())
        } finally {
            store.save(previous)
        }
    }

    @Test
    fun costMenusEditTheirSourceAndRecalculateWithoutDuplicatingPayments() {
        val store = ProjectStore(app.activity)
        val previous = store.load()
        val stage = Stage(name = "Etapa editável", budget = 20_000)
        val purchase = Purchase(name = "Compra editável", total = 12_000, installmentCount = 3)
        val other = Purchase(name = "Outra compra", total = 30_000)
        val payment = Payment(kind = CostKind.MATERIAL, targetId = purchase.id, amount = 4_000,
            payer = "Pagador de teste", method = "Pix", receipt = "Comprovante de teste")
        val labor = Payment(targetId = stage.id, amount = 10_000)
        val project = Project(stages = listOf(stage), purchases = listOf(purchase, other), payments = listOf(payment, labor))
        try {
            store.save(project)
            app.activityRule.scenario.recreate()
            app.onNode(hasText("Compras") and hasClickAction()).performClick()
            app.onNodeWithText("Tela cheia").performClick()
            editCost(purchase.id, fullscreen = true)
            app.onNodeWithTag("table-fullscreen").assertDoesNotExist()
            app.onNodeWithText("Total do documento ou da cotação (R$)").performScrollTo().performTextReplacement("150,00")
            saveEditedRecord()
            val savedPurchase = store.load().purchases.single { it.id == purchase.id }
            assertEquals(15_000L, savedPurchase.total)
            assertEquals(3, savedPurchase.installmentCount)
            assertEquals(other, store.load().purchases.single { it.id == other.id })
            assertEquals(project.payments, store.load().payments)
            assertEquals(11_000L, Balance(store.load()).materialOutstanding(savedPurchase))

            app.onNodeWithText("Etapas").performClick()
            editCost(stage.id)
            app.onNodeWithText("Valor da etapa (R$)").performScrollTo().performTextReplacement("300,00")
            saveEditedRecord()
            assertEquals(30_000L, store.load().stages.single().budget)
            assertEquals(project.payments, store.load().payments)

            app.onNode(hasText("Pagamentos") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick) { it() }
            editCost(payment.id)
            app.onNodeWithText("Valor pago (R$)").performScrollTo().performTextReplacement("50,00")
            saveEditedRecord()
            val savedPayment = store.load().payments.single { it.id == payment.id }
            assertEquals(payment.copy(amount = 5_000), savedPayment)
            assertEquals(10_000L, Balance(store.load()).materialOutstanding(savedPurchase))

            app.onNodeWithText("A pagar").performScrollTo().performClick()
            editCost("${CostKind.MATERIAL}/${purchase.id}")
            app.onNodeWithText("Nome da compra ou serviço").performTextReplacement("Compra revisada")
            saveEditedRecord()
            assertEquals("Compra revisada", store.load().purchases.single { it.id == purchase.id }.name)
            editCost("${CostKind.LABOR}/${stage.id}")
            app.onNodeWithText("Nome da etapa").performTextReplacement("Etapa revisada")
            saveEditedRecord()
            assertEquals("Etapa revisada", store.load().stages.single().name)
            assertEquals(listOf(savedPayment, labor), store.load().payments)
        } finally {
            store.save(previous)
        }
    }

    private fun saveEditedRecord() {
        closeKeyboard()
        app.onNodeWithText("Salvar").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        app.waitForIdle()
    }

    private fun closeKeyboard() {
        app.activity.runOnUiThread {
            val view = app.activity.window.decorView
            app.activity.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
        }
        app.waitForIdle()
        if (Build.VERSION.SDK_INT >= 30) {
            app.waitUntil(5_000) {
                val insets = app.activity.window.decorView.rootWindowInsets
                insets == null || (!insets.isVisible(WindowInsets.Type.ime()) && insets.getInsets(WindowInsets.Type.ime()).bottom == 0)
            }
        }
        app.waitForIdle()
    }

    private fun editCost(id: String, fullscreen: Boolean = false) {
        closeKeyboard()
        val cell = hasTestTag("table-cost-$id-0")
        val target = if (fullscreen) cell and hasAnyAncestor(hasTestTag("table-fullscreen")) else cell
        try {
            app.waitUntil(5_000) {
                runCatching { app.onNode(target, useUnmergedTree = true).assertExists(); true }.getOrDefault(false)
            }
            app.onNode(target, useUnmergedTree = true).performScrollTo().assertIsDisplayed().performClick()
            app.waitUntil(5_000) {
                runCatching { app.onNodeWithText("Editar dados").assertIsDisplayed(); true }.getOrDefault(false)
            }
        } catch (failure: Throwable) {
            val folder = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { bitmap ->
                File(folder, "custo-erro.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            File(folder, "custo-erro.txt").writeText(
                "Registro: $id\n" + runCatching { app.onNode(target, useUnmergedTree = true).printToString() }.getOrDefault("Não localizado") +
                    "\nOpção:\n" + runCatching { app.onNodeWithText("Editar dados").printToString() }.getOrDefault("Não localizada"))
            throw failure
        }
        app.onNodeWithText("Editar dados").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
    }

    @Test
    fun tablesShowPaymentStatesKeepNamesDuringScrollingAndOpenPendingPayments() {
        val store = ProjectStore(app.activity)
        val previous = store.load()
        val today = LocalDate.now()
        val stage = Stage(name = "Alvenaria", budget = 20_000, progress = 50,
            plannedStart = today.minusDays(7), plannedEnd = today.plusDays(7))
        val paid = Purchase(name = "Cimento", supplier = "Loja Exemplo", total = 10_000, installmentCount = 1,
            payer = "Pessoa A", method = "PIX")
        val partial = Purchase(name = "Revestimento", supplier = "Loja Exemplo", total = 12_000, installmentCount = 3,
            payer = "Pessoa B", method = "Cartão")
        val unpaid = Purchase(name = "Perfis metálicos", total = 15_000, dueDate = today.plusDays(1))
        val project = Project(stages = listOf(stage,
            Stage(name = "Cobertura", budget = 80_000, progress = 0, plannedStart = today.plusDays(7), plannedEnd = today.plusDays(15)),
            Stage(name = "Acabamentos", budget = 60_000, progress = 0, plannedStart = today.plusDays(15), plannedEnd = today.plusDays(22))),
            purchases = listOf(paid, partial, unpaid,
                Purchase(name = "Instalação do forro", total = 36_000, installmentCount = 6, nature = CostNature.SERVICE),
                Purchase(name = "Argamassa", total = 4_800, installmentCount = 1),
                Purchase(name = "Iluminação", total = 18_000, installmentCount = 3)), payments = listOf(
            Payment(kind = CostKind.MATERIAL, targetId = paid.id, amount = 10_000, date = today, payer = "Pessoa A", method = "PIX"),
            Payment(kind = CostKind.MATERIAL, targetId = partial.id, amount = 4_000, date = today, payer = "Pessoa B", method = "Cartão"),
            Payment(targetId = stage.id, amount = 10_000, date = today, payer = "Pessoa A", method = "PIX"),
        ))
        try {
            store.save(project)
            app.activityRule.scenario.recreate()
            app.onNode(hasText("Compras") and hasClickAction()).performClick()
            app.onNodeWithContentDescription("Pago", useUnmergedTree = true).assertIsDisplayed()
            app.onNodeWithContentDescription("Parcial", useUnmergedTree = true).assertIsDisplayed()
            app.onAllNodes(androidx.compose.ui.test.hasContentDescription("Em aberto"), useUnmergedTree = true)[0].assertIsDisplayed()
            val rowHeight = app.onNodeWithTag("table-row-${partial.id}").fetchSemanticsNode().boundsInRoot.height /
                app.activity.resources.displayMetrics.density
            assertTrue("A tabela deve usar linhas compactas", rowHeight <= 56f)
            app.onNodeWithTag("table-total-0").assertTextEquals(95_800L.brl())
            app.onNodeWithTag("table-total-1").assertTextEquals(14_000L.brl())
            app.onNodeWithTag("table-total-2").assertTextEquals(81_800L.brl())
            screenshot("compras.png")
            wideScreenshot("compras-planilha.png")
            app.onNodeWithTag("table-values-${partial.id}", useUnmergedTree = true).performTouchInput { swipeLeft() }
            app.onNodeWithText("Revestimento").assertIsDisplayed()
            screenshot("compras-colunas.png")

            app.onNodeWithText("Etapas").performClick()
            app.onNodeWithText("50%").assertExists()
            app.onNodeWithTag("table-total-0").assertTextEquals(160_000L.brl())
            app.onNodeWithTag("table-total-1").assertTextEquals(10_000L.brl())
            app.onNodeWithTag("table-total-2").assertTextEquals(150_000L.brl())
            screenshot("etapas.png")
            wideScreenshot("etapas-planilha.png")

            app.onNode(hasText("Pagamentos") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithTag("table-total-0").assertTextEquals(24_000L.brl())
            screenshot("pagamentos.png")
            wideScreenshot("pagamentos-planilha.png")
            app.onNodeWithText("A pagar").performScrollTo().performClick()
            app.onNodeWithTag("table-total-0").assertTextEquals(231_800L.brl())
            app.onNodeWithText("Perfis metálicos").assertIsDisplayed()
            screenshot("pagamentos-em-aberto.png")
            wideScreenshot("pagamentos-em-aberto-planilha.png")
            app.onNodeWithText("Perfis metálicos").performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithText("Valor pago (R$)").performTextReplacement("150,00")
            app.onNodeWithText("Salvar").performClick()
            assertEquals(15_000L, Balance(store.load()).paid(CostKind.MATERIAL, unpaid.id))
            app.onNodeWithText("Perfis metálicos").assertDoesNotExist()
            assertEquals(3, store.load().purchases.single { it.id == partial.id }.installmentCount)
        } finally {
            app.activity.runOnUiThread { app.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            store.save(previous)
        }
    }

    private fun wideScreenshot(name: String) {
        app.onNodeWithText("Tela cheia").performClick()
        app.activity.runOnUiThread { app.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        app.waitUntil(15_000) { app.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        app.waitForIdle()
        val folder = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
        val bitmap = app.onNodeWithTag("table-fullscreen").captureToImage().asAndroidBitmap()
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        app.onNodeWithText("Fechar tabela").performClick()
        app.activity.runOnUiThread { app.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        app.waitUntil(15_000) { app.activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
        app.waitForIdle()
    }

    private fun screenshot(name: String) {
        val folder = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
        val bitmap = app.onRoot().captureToImage().asAndroidBitmap()
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
