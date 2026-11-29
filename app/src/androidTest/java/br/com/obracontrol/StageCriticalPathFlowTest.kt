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
import java.io.File
import java.time.LocalDate

class StageCriticalPathFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val day = LocalDate.now()
    private fun example() = Project(name = "Etapas e caminho crítico · dados fictícios", stages = listOf(
        Stage(id = "b", name = "Montagem", budget = 100_001, plannedStart = day, plannedEnd = day.plusDays(4), requiredPurchaseIds = listOf("p"), activities = listOf(
            LaborActivity(id = "late", name = "Instalar bancada", plannedStart = day.plusDays(3), plannedEnd = day.plusDays(4)),
            LaborActivity(id = "early", name = "Montar estrutura", plannedStart = day, plannedEnd = day.plusDays(1)))),
        Stage(id = "a", name = "Preparação", plannedStart = day, plannedEnd = day.plusDays(2))),
        purchases = listOf(Purchase(id = "p", name = "Estrutura e fixadores", stageId = "b", total = 60_000, deliveryExpected = day.plusDays(3))),
        payments = listOf(Payment(id = "pay", targetId = "b", amount = 20_000, date = day)))

    @Test fun stageDependencySortsTasksAndExposesTheCriticalBranchWithoutChangingStoredAllocation() {
        val store = ProjectStore(app.activity); val previous = store.load(); val project = example()
        try {
            store.save(project); app.activityRule.scenario.recreate(); tab("Etapas"); tab("Gantt")
            click("gantt-edit-b")
            app.onNodeWithTag("start-links-picker").performScrollTo().performClick()
            app.onNodeWithTag("dependency-type-LABOR").performClick()
            app.onNodeWithTag("dependency-option-stage/a").performClick()
            app.onNodeWithTag("dependency-apply").performClick()
            app.onNodeWithText("Salvar").performSemanticsAction(SemanticsActions.OnClick) { it() }
            val saved = store.load(); assertEquals(listOf("a"), saved.stages.first().predecessorStageIds)
            assertEquals(project.payments, saved.payments); assertEquals("late", saved.stages.first().activities.first().id)
            assertEquals(listOf(50_001L, 50_000L), saved.stages.first().laborAllocation().rows.map { it.amount })
            assertEquals(day.plusDays(6), ActivitySchedule(saved).period("b", "late")?.start)
            app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick(); click("gantt-labor-toggle-b")
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            val early = app.onNodeWithTag("gantt-activity-b-early").getUnclippedBoundsInRoot()
            val late = app.onNodeWithTag("gantt-activity-b-late").getUnclippedBoundsInRoot()
            assertTrue(early.top < late.top)
            app.onNodeWithTag("gantt-activity-b-late").assert(hasContentDescription("Caminho crítico", substring = true))
            app.onNodeWithTag("gantt-activity-b-early").assert(!hasContentDescription("Caminho crítico", substring = true))
            click("gantt-critical-path")
            app.onNodeWithTag("critical-item-${ActivityRef("b", "late").rowKey}").assertExists()
            app.onNodeWithTag("critical-item-${ActivityRef("b", "early").rowKey}").assertDoesNotExist()
            app.onNodeWithText("Destacar no Gantt").performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithText("Destacar no Gantt").assertIsOff()
            app.activityRule.scenario.recreate(); app.onNodeWithText("Destacar no Gantt").assertIsOff()
            app.onNodeWithText("Destacar no Gantt").performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithText("Fechar").performClick()
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0); click("gantt-materials-toggle-b")
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            app.onNodeWithTag("gantt-dependencies").assert(hasContentDescription("1 vínculos entre etapas", substring = true))
            screenshot("Gantt-Materiais-Primeiro-Celular-2.15.1.png")
            app.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            app.waitUntil(10_000) { app.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }; app.waitForIdle()
            screenshot("Gantt-Materiais-Primeiro-Paisagem-2.15.1.png")
            assertEquals(saved, store.load()); assertEquals(saved, ProjectCodec.decode(ProjectCodec.encode(saved)))
        } finally {
            app.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }; store.save(previous)
        }
    }

    @Test fun reportStartsCompactAndKeepsTheChosenLayoutAfterRecreation() {
        val store = ProjectStore(app.activity); val previous = store.load()
        try {
            store.save(example()); app.activityRule.scenario.recreate(); tab("Relatório")
            app.onNodeWithText("Compacto").assertIsSelected()
            app.onNodeWithTag("report-export-pdf").assert(hasText("Gerar PDF compacto"))
            app.onNodeWithText("Completo").performClick()
            app.onNodeWithTag("report-export-pdf").assert(hasText("Gerar PDF completo"))
            app.activityRule.scenario.recreate(); app.onNodeWithText("Completo").assertIsSelected()
        } finally { store.save(previous) }
    }
    private fun click(tag: String) = app.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun tab(label: String) = app.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun screenshot(name: String) {
        val bitmap = app.onNodeWithTag("full-screen-chart").captureToImage().asAndroidBitmap()
        val folder = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
