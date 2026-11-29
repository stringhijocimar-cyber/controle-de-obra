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

class GanttDependenciesFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val today = LocalDate.now()
    private fun example(): Project {
        val a = LaborActivity(id = "a", name = "Caixas e dutos", progress = 100,
            plannedStart = today.minusDays(4), plannedEnd = today.minusDays(3), actualEnd = today.minusDays(3))
        val b = LaborActivity(id = "b", name = "Ligar fiação", plannedStart = today.minusDays(4), plannedEnd = today.minusDays(3))
        val c = LaborActivity(id = "c", name = "Instalar tomadas", plannedStart = today.plusDays(4), plannedEnd = today.plusDays(6), predecessors = listOf(ActivityRef("s", "b")))
        val stage = Stage(id = "s", name = "Instalações elétricas", budget = 90_000,
            plannedStart = today.minusDays(4), plannedEnd = today.plusDays(8), activities = listOf(a, b, c))
        return Project(name = "Vínculos e detalhes · dados fictícios", stages = listOf(stage,
            Stage(id = "t", name = "Acabamento", plannedStart = today.plusDays(7), plannedEnd = today.plusDays(12))),
            purchases = listOf(Purchase(id = "p", name = "Quadro elétrico", stageId = "s", total = 30_000,
                deliveryExpected = today.minusDays(5), receivedDate = today.minusDays(5)),
                Purchase(id = "q", name = "Fios e tomadas", stageId = "s", total = 15_000, deliveryExpected = today.plusDays(1))),
            payments = listOf(Payment(targetId = "s", amount = 30_000, date = today.minusDays(3))))
    }

    @Test fun finishStartLinksAreEditableAndDetailsStayUnderTheirOwnLaneInCompactRows() {
        val store = ProjectStore(app.activity); val previous = store.load(); val project = example()
        try {
            store.save(project); app.activityRule.scenario.recreate(); openGantt()
            click("gantt-labor-toggle-s")
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-activity-s-b"))
            app.onNodeWithTag("gantt-activity-s-b").performClick()
            app.onNodeWithTag("start-links-picker").performScrollTo().performClick()
            app.onNodeWithTag("dependency-type-LABOR").performClick()
            app.onNodeWithTag("dependency-option-${ActivityRef("s", "a").rowKey}").performClick()
            app.onNodeWithTag("dependency-apply").performClick()
            // A successor is excluded; cycles cannot be chosen in the picker.
            app.onNodeWithText("Salvar").performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.waitUntil(5_000) { app.onAllNodesWithTag("gantt-stage-list").fetchSemanticsNodes().isNotEmpty() }
            val saved = store.load()
            assertEquals(listOf(ActivityRef("s", "a")), saved.stages.first().activities[1].predecessors)
            assertEquals(GanttPeriod(today.minusDays(2), today.minusDays(1)), ActivitySchedule(saved).period("s", "b"))
            assertEquals(project.payments, saved.payments); assertEquals(Balance(project).total, Balance(saved).total)
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            click("gantt-materials-toggle-s")
            val body = app.onNodeWithTag("gantt-stage-list")
            body.performScrollToIndex(0)
            val mo = app.onNodeWithTag("gantt-lane-execution-s").getUnclippedBoundsInRoot()
            val task = app.onNodeWithTag("gantt-activity-s-a").getUnclippedBoundsInRoot()
            val mat = app.onNodeWithTag("gantt-lane-materials-s").getUnclippedBoundsInRoot()
            val order = app.onNodeWithTag("gantt-delivery-p").getUnclippedBoundsInRoot()
            assertTrue(mat.bottom <= order.top); assertTrue(order.bottom <= mo.top); assertTrue(mo.bottom <= task.top)
            assertTrue("Activity detail is compact", (task.bottom - task.top).value <= 44)
            app.onNodeWithTag("gantt-dependencies").assert(hasContentDescription("2 vínculos término/início", substring = true))
            screenshot("Gantt-Vinculos-Celular-2.13.0.png")
            orient(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            body.performScrollToNode(hasTestTag("gantt-activity-s-a"))
            screenshot("Gantt-Vinculos-Paisagem-2.13.0.png")
            app.activityRule.scenario.recreate()
            assertEquals(saved, store.load()); assertEquals(saved, ProjectCodec.decode(ProjectCodec.encode(saved)))
        } finally {
            app.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }; store.save(previous)
        }
    }

    @Test fun emptyExpansionIsCompactAndTheMaterialReceiptStillUsesItsOriginalRecord() {
        val store = ProjectStore(app.activity); val previous = store.load(); val project = example()
        try {
            store.save(project); app.activityRule.scenario.recreate(); openGantt()
            click("gantt-labor-toggle-t")
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-labor-list-t"))
            val header = app.onNodeWithTag("gantt-labor-list-t").getUnclippedBoundsInRoot()
            assertTrue((header.bottom - header.top).value <= 32)
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0); click("gantt-materials-toggle-s")
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-delivery-p"))
            app.onNodeWithTag("gantt-delivery-p").performClick()
            app.onNodeWithText("Entrega e recebimento").assertIsDisplayed()
            assertEquals(project, store.load())
        } finally { store.save(previous) }
    }
    @Test fun recordedFinishWithoutPlannedDatesStillDrawsItsCrossStageLink() {
        val store = ProjectStore(app.activity); val previous = store.load()
        val a = LaborActivity(id = "a", name = "Conferência concluída", progress = 100, actualEnd = today.minusDays(1))
        val b = LaborActivity(id = "b", name = "Montagem", plannedStart = today, plannedEnd = today.plusDays(2),
            predecessors = listOf(ActivityRef("u", "a")))
        val project = Project(name = "Término real · dados fictícios", stages = listOf(
            Stage(id = "u", name = "Preparação", activities = listOf(a)),
            Stage(id = "v", name = "Execução", plannedStart = today, plannedEnd = today.plusDays(4), activities = listOf(b))))
        try {
            store.save(project); app.activityRule.scenario.recreate(); openGantt()
            click("gantt-labor-toggle-u"); click("gantt-labor-toggle-v")
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            app.onNodeWithTag("gantt-activity-u-a").assertIsDisplayed()
            app.onNodeWithTag("gantt-activity-v-b").assertIsDisplayed()
            app.onNodeWithTag("gantt-dependencies").assert(hasContentDescription("1 vínculos término/início", substring = true))
            screenshot("Gantt-Vinculo-Termino-Real-2.13.0.png")
            assertEquals(project, store.load())
        } finally { store.save(previous) }
    }

    private fun click(tag: String) = app.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun openGantt() {
        tab("Etapas"); tab("Gantt"); app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick()
    }
    private fun tab(name: String) = app.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
    private fun orient(request: Int, expected: Int) {
        app.activityRule.scenario.onActivity { it.requestedOrientation = request }
        app.waitUntil(10_000) { app.activity.resources.configuration.orientation == expected }; app.waitForIdle()
    }
    private fun screenshot(name: String) {
        val image = app.onNodeWithTag("full-screen-chart").captureToImage().asAndroidBitmap()
        val folder = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
        File(folder, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
