package br.com.obracontrol

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate

class GanttColumnsFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val today = LocalDate.now()

    private fun example(): Project {
        val names = listOf("Contrapiso e muro", "Estrutura da cobertura", "Instalações elétricas", "Instalações hidráulicas", "Bancada gourmet", "Revestimentos", "Pintura e acabamento")
        val values = listOf(100, 66, 50, 25, 40, 0, 0)
        val stages = names.mapIndexed { index, name ->
            Stage(name = name, budget = 200_000, progress = values[index],
                plannedStart = today.minusDays(28L - index * 5), plannedEnd = today.minusDays(18L - index * 8),
                actualEnd = if (index == 0) today.minusDays(18) else null)
        }
        val stage = stages.first().copy(activities = listOf(LaborActivity(name = "Regularização", progress = 100)))
        val orders = listOf(
            Purchase(name = "Areia e cimento", total = 50_000, stageId = stage.id,
                deliveryExpected = today.minusDays(27), receivedDate = today.minusDays(27)),
            Purchase(name = "Perfis e fixadores", total = 100_000, stageId = stages[1].id,
                deliveryExpected = today.minusDays(18), receivedProgress = 75),
        )
        return Project(name = "Cronograma em colunas · dados fictícios", stages = listOf(stage) + stages.drop(1), purchases = orders,
            payments = listOf(Payment(targetId = stage.id, amount = 50_000, date = today.minusDays(20))), ganttScale = GanttScale.MONTHS)
    }

    @Test fun compactColumnsShowMoreStagesKeepTheChartVisibleAndAdaptWhenRotated() {
        val store = ProjectStore(app.activity); val previous = store.load(); val project = example(); val stage = project.stages.first()
        try {
            store.save(project); app.activityRule.scenario.recreate()
            tab("Etapas"); tab("Gantt")
            app.onNodeWithTag("gantt-table").performScrollTo()
            screenshot("Gantt-Colunas-Celular-2.12.0.png")
            app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick()
            app.onNodeWithTag("gantt-progress-header").assertIsDisplayed()
            app.onNodeWithTag("gantt-status-header").assertDoesNotExist()
            // Five complete stage summaries fit together; the old 136 dp rows could not do this.
            project.stages.take(5).forEach { app.onNodeWithTag("gantt-row-${it.id}").assertIsDisplayed() }
            val bars = app.onNodeWithTag("gantt-bars-${stage.id}", useUnmergedTree = true)
            val chart = bars.getUnclippedBoundsInRoot()
            assertTrue("Timeline still has space on a phone", (chart.right - chart.left).value >= 120f)
            val advance = app.onNodeWithTag("gantt-progress-column-${stage.id}", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals(advance.right.value, chart.left.value, 1f)
            app.onNodeWithTag("gantt-general-${stage.id}", useUnmergedTree = true).assertTextEquals("100%")
            app.onNodeWithTag("gantt-general-${project.stages[1].id}", useUnmergedTree = true).assertTextEquals("70,5%")
            screenshot("Gantt-Colunas-Tela-Cheia-2.12.0.png", "full-screen-chart")
            app.onNodeWithTag("gantt-labor-toggle-${stage.id}", useUnmergedTree = true).performClick()
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-activity-${stage.id}-${stage.activities.single().id}"))
            app.onNodeWithTag("gantt-activity-${stage.id}-${stage.activities.single().id}").assertIsDisplayed()
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            app.onNodeWithTag("gantt-labor-toggle-${stage.id}", useUnmergedTree = true).performClick()
            app.onNodeWithTag("gantt-materials-toggle-${stage.id}", useUnmergedTree = true).performClick()
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-delivery-${project.purchases.first().id}"))
            app.onNodeWithTag("gantt-delivery-${project.purchases.first().id}").assertIsDisplayed()
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            app.onNodeWithTag("gantt-materials-toggle-${stage.id}", useUnmergedTree = true).performClick()
            orient(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            app.onNodeWithTag("gantt-status-header").assertIsDisplayed().assertTextEquals("Situação")
            app.onNodeWithTag("gantt-duration-header").assertIsDisplayed().assertTextEquals("Prazo")
            app.onNodeWithTag("gantt-status-${stage.id}", useUnmergedTree = true).assertTextEquals("Concluída")
            app.onNodeWithTag("gantt-duration-${stage.id}", useUnmergedTree = true).assertTextEquals("11 d")
            screenshot("Gantt-Colunas-Paisagem-2.12.0.png", "full-screen-chart")
            bars.performClick()
            app.onNodeWithTag("gantt-details").assertIsDisplayed()
            app.onNodeWithTag("gantt-details-close").performClick()
            orient(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            app.onNodeWithTag("gantt-status-header").assertDoesNotExist()
            app.onNodeWithTag("gantt-progress-header").assertIsDisplayed()
            assertEquals(project, store.load())
        } finally {
            app.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            store.save(previous)
        }
    }

    @Test fun enlargedPhoneTextKeepsPercentagesAndExpansionActionsVisible() {
        val store = ProjectStore(app.activity); val previous = store.load(); val project = example()
        val oldScale = app.activity.resources.configuration.fontScale
        try {
            store.save(project)
            fontScale(1.6f)
            app.activityRule.scenario.recreate()
            app.waitUntil(10_000) { app.activity.resources.configuration.fontScale > 1.5f }
            tab("Etapas"); tab("Gantt")
            app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick()
            val id = project.stages.first().id
            listOf("general", "execution", "materials").forEach { key ->
                app.onNodeWithTag("gantt-$key-$id", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("100%")
            }
            screenshot("Gantt-Colunas-Fonte-Ampliada-2.12.0.png", "full-screen-chart")
            app.onNodeWithTag("gantt-materials-toggle-$id", useUnmergedTree = true).performClick()
            app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag("gantt-material-list-$id"))
            app.onNodeWithTag("gantt-material-list-$id").assertIsDisplayed()
            assertEquals(project, store.load())
        } finally { fontScale(oldScale); store.save(previous) }
    }

    private fun fontScale(value: Float) {
        ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("settings put system font_scale $value")).use { it.readBytes() }
    }
    private fun orient(request: Int, expected: Int) {
        app.activityRule.scenario.onActivity { it.requestedOrientation = request }
        app.waitUntil(10_000) { app.activity.resources.configuration.orientation == expected }; app.waitForIdle()
    }
    private fun tab(label: String) = app.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        .performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun screenshot(name: String, tag: String? = null) {
        val image = (if (tag == null) app.onRoot() else app.onNodeWithTag(tag)).captureToImage().asAndroidBitmap()
        val folder = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
        File(folder, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
