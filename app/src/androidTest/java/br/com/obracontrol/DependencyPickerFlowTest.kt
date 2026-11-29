package br.com.obracontrol

import android.graphics.Bitmap
import android.content.pm.ActivityInfo
import android.content.res.Configuration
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
import java.time.LocalDate

class DependencyPickerFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val day = LocalDate.now()
    private fun example() = Project(name = "Vínculos com filtros · dados fictícios", stages = listOf(
        Stage(id = "u", name = "Preparação", budget = 20_000, plannedStart = day.minusDays(2), plannedEnd = day.minusDays(1), dueDate = day.plusDays(20)),
        Stage(id = "s", name = "Montagem", budget = 120_001, plannedStart = day, plannedEnd = day.plusDays(2), dueDate = day.plusDays(21),
            activities = listOf(LaborActivity(id = "a", name = "Montar estrutura", plannedStart = day, plannedEnd = day),
                LaborActivity(id = "b", name = "Instalar bancada", plannedStart = day.plusDays(1), plannedEnd = day.plusDays(2)))),
    ), purchases = listOf(
        Purchase(id = "p", name = "Aço e fixadores", stageId = "u", total = 50_000, deliveryExpected = day.plusDays(4), dueDate = day.plusDays(10)),
        Purchase(id = "r", name = "Aço e fixadores", stageId = "s", total = 15_000, deliveryExpected = day.plusDays(3), dueDate = day.plusDays(11)),
        Purchase(id = "q", name = "Vidro sob medida", nature = CostNature.SERVICE, total = 80_000, deliveryExpected = day.plusDays(5), dueDate = day.plusDays(12)),
    ), payments = listOf(Payment(id = "pay", targetId = "s", amount = 10_000, date = day)),
        scheduledPayments = listOf(ScheduledPayment(id = "parcel", kind = CostKind.MATERIAL, targetId = "p", amount = 50_000, date = day.plusDays(10))))

    @Test fun filtersAndSearchKeepSelectionsAcrossTypesAndRecreationAndCancelDiscardsTheDraft() {
        val store = ProjectStore(app.activity); val previous = store.load(); val p = example()
        try {
            store.save(p); app.activityRule.scenario.recreate(); gantt()
            click("gantt-edit-s")
            app.onNodeWithTag("start-links-picker").performScrollTo().performClick()
            click("dependency-type-MATERIAL"); stage("Preparação"); search("ACO")
            app.onNodeWithTag("dependency-option-delivery/p").assertExists()
            app.onNodeWithTag("dependency-option-delivery/r").assertDoesNotExist()
            click("dependency-option-delivery/p")
            click("dependency-type-SERVICE"); stage("Todas as etapas"); search("vidro")
            choose("delivery/q")
            app.onNodeWithTag("dependency-count").assertTextEquals("2 selecionado(s)")
            app.activityRule.scenario.recreate()
            app.onNodeWithTag("dependency-type-SERVICE").assertIsSelected()
            app.onNodeWithTag("dependency-option-delivery/q").assertIsOn()
            orient(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            app.onNodeWithTag("dependency-apply").assertIsDisplayed()
            val choices = app.onNodeWithTag("dependency-options").getUnclippedBoundsInRoot()
            assertTrue("Landscape keeps room for the selectable items", (choices.bottom - choices.top).value > 50f)
            app.onNodeWithTag("dependency-option-delivery/q").assertIsDisplayed().assertIsOn()
            screenshot("Vinculos-Filtros-Paisagem-2.16.0.png", "dependency-picker")
            orient(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            screenshot("Vinculos-Filtros-2.16.0.png", "dependency-picker")
            click("dependency-cancel")
            assertEquals(p, store.load())
            app.onNodeWithTag("required-delivery-p").assertDoesNotExist()
            app.onNodeWithTag("start-links-picker").performScrollTo().performClick()
            app.onNodeWithTag("dependency-count").assertTextEquals("0 selecionado(s)")
            choose("delivery/p"); choose("delivery/q"); click("dependency-apply"); save()
            val saved = store.load()
            assertEquals(listOf("p", "q"), saved.stages.last().requiredPurchaseIds)
            assertEquals(day.plusDays(5), ActivitySchedule(saved).period("s", "a")?.start)
            assertEquals(p.purchases, saved.purchases)
            assertEquals(p.payments, saved.payments); assertEquals(p.scheduledPayments, saved.scheduledPayments)
            assertEquals(saved, ProjectCodec.decode(ProjectCodec.encode(saved)))
            app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick()
            app.onNodeWithTag("gantt-delivery-link-summary").assert(hasText("2 vínculo(s)", substring = true))
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-lane-execution-s"))
            val labor = app.onNodeWithTag("gantt-labor-toggle-s", useUnmergedTree = true)
            if (labor.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Lista fechada") click("gantt-labor-toggle-s")
            scroll("gantt-labor-list-s-links"); click("gantt-labor-list-s-links")
            app.onNodeWithText("Vínculos da etapa inteira").assertIsDisplayed()
            app.onNodeWithTag("start-links-picker").performScrollTo().performClick()
            click("dependency-type-LABOR"); choose("stage/u"); click("dependency-apply"); save()
            val withPrevious = store.load()
            assertEquals(listOf("u"), withPrevious.stages.last().predecessorStageIds)
            assertEquals(listOf("p", "q"), withPrevious.stages.last().requiredPurchaseIds)
            assertEquals(p.payments, withPrevious.payments); assertEquals(p.scheduledPayments, withPrevious.scheduledPayments)
            assertEquals(p.stages.last().laborAllocation().rows.map { it.amount }, withPrevious.stages.last().laborAllocation().rows.map { it.amount })
            scroll("gantt-lane-execution-s")
            screenshot("Gantt-Vinculos-Filtrados-2.16.0.png", "full-screen-chart")
        } catch (failure: Throwable) {
            runCatching {
                screenshot("Vinculos-Falha-2.16.0.png", "dependency-picker")
                File(app.activity.filesDir, "screenshots/Vinculos-Falha-2.16.0.txt").writeText(app.onNodeWithTag("dependency-picker").printToString())
            }
            throw failure
        } finally {
            app.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            store.save(previous)
        }
    }

    @Test fun deliveryCanLinkAnActivityFromAnotherStageAndItsReceiptRecalculatesTheSameActivity() {
        val store = ProjectStore(app.activity); val previous = store.load(); val p = example()
        try {
            store.save(p); app.activityRule.scenario.recreate(); gantt()
            app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick()
            click("gantt-materials-toggle-u"); scroll("gantt-delivery-p"); click("gantt-delivery-p")
            app.onNodeWithTag("delivery-labor-picker").performScrollTo().performClick()
            stage("Montagem")
            choose(ActivityRef("s", "b").rowKey); click("dependency-apply")
            save()
            val linked = store.load()
            assertEquals(listOf("p"), linked.stages.last().activities.last().requiredPurchaseIds)
            assertTrue(linked.stages.last().requiredPurchaseIds.isEmpty())
            assertEquals(day.plusDays(4), ActivitySchedule(linked).period("s", "b")?.start)
            scroll("gantt-activity-s-b")
            app.onNodeWithTag("gantt-dependencies").assert(hasContentDescription("1 vínculos entrega/início", substring = true))
            screenshot("Gantt-Material-Mao-Obra-2.16.0.png", "full-screen-chart")
            scroll("gantt-delivery-s-p"); click("gantt-delivery-s-p")
            app.onNodeWithTag("delivery-target-${ActivityRef("s", "b").rowKey}").performScrollTo().assertIsDisplayed()
            app.onNodeWithText("Recebido integralmente").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
            save()
            val received = store.load()
            assertEquals(day, received.purchases.first().receivedDate)
            assertEquals(day.plusDays(1), ActivitySchedule(received).period("s", "b")?.start)
            assertEquals(linked.stages, received.stages)
            assertEquals(p.purchases.map { it.id }, received.purchases.map { it.id })
            assertEquals(p.payments, received.payments); assertEquals(p.scheduledPayments, received.scheduledPayments)
            assertEquals(CostPaymentCalendar(p).entries, CostPaymentCalendar(received).entries)
            assertEquals(Balance(p).total, Balance(received).total)
            assertEquals(received, ProjectCodec.decode(ProjectCodec.encode(received)))
        } finally { store.save(previous) }
    }

    private fun gantt() { tab("Etapas"); tab("Gantt") }
    private fun tab(label: String) = app.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun click(tag: String) = app.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun scroll(tag: String) = app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag(tag))
    private fun choose(key: String) { app.onNodeWithTag("dependency-options").performScrollToNode(hasTestTag("dependency-option-$key")); click("dependency-option-$key") }
    private fun stage(label: String) {
        app.onNodeWithText("Etapa", useUnmergedTree = true).performClick()
        app.onNode(hasText(label) and hasAnyAncestor(isPopup())).performClick()
    }
    private fun search(value: String) {
        app.onNodeWithTag("dependency-search").performTextReplacement(value)
        app.onNodeWithTag("dependency-search").performImeAction()
        app.waitForIdle()
    }
    private fun orient(request: Int, expected: Int) {
        app.activityRule.scenario.onActivity { it.requestedOrientation = request }
        app.waitUntil(10_000) { app.activity.resources.configuration.orientation == expected }; app.waitForIdle()
    }
    private fun save() = app.onNodeWithText("Salvar").performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun screenshot(name: String, tag: String) {
        val bitmap = app.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val folder = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
