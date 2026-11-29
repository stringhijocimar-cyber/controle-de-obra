package br.com.obracontrol

import android.content.pm.ActivityInfo
import android.content.res.Configuration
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

class MaterialRequirementsFlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val today = LocalDate.now()
    private fun example(linked: Boolean = false): Project {
        val a = LaborActivity(id = "a", name = "Montar estrutura", plannedStart = today, plannedEnd = today.plusDays(2))
        val b = LaborActivity(id = "b", name = "Instalar bancada", plannedStart = today.plusDays(3), plannedEnd = today.plusDays(4),
            requiredPurchaseIds = if (linked) listOf("q") else emptyList())
        return Project(name = "Entregas e mão de obra · dados fictícios", stages = listOf(Stage(id = "s", name = "Bancada gourmet",
            budget = 180_000, plannedStart = today, plannedEnd = today.plusDays(4), dueDate = today.plusDays(15), activities = listOf(a, b),
            requiredPurchaseIds = if (linked) listOf("p") else emptyList())),
            purchases = listOf(Purchase(id = "p", name = "Estrutura metálica", stageId = "s", total = 80_000, deliveryExpected = today.plusDays(3), receivedProgress = 40),
                Purchase(id = "q", name = "Pedra sob medida", nature = CostNature.SERVICE, total = 120_000, deliveryExpected = today.plusDays(6))),
            payments = listOf(Payment(id = "pay", targetId = "s", amount = 40_000, date = today)),
            scheduledPayments = listOf(ScheduledPayment(id = "parcel", kind = CostKind.MATERIAL, targetId = "p", amount = 80_000, date = today.plusDays(10))))
    }

    @Test fun stageAndTaskCanSelectOriginalDeliveriesAndSaveTheirForecastsAndBackup() {
        val store = ProjectStore(app.activity); val previous = store.load(); val p = example()
        try {
            store.save(p); app.activityRule.scenario.recreate(); gantt(false)
            app.onNodeWithText("Bancada gourmet").performClick()
            selectDelivery("Estrutura metálica"); save()
            assertEquals(listOf("p"), store.load().stages.single().requiredPurchaseIds)
            app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick()
            click("gantt-labor-toggle-s"); scroll("gantt-activity-s-b"); click("gantt-activity-s-b")
            selectDelivery("Pedra sob medida")
            app.onNodeWithTag("required-delivery-p").performScrollTo().assertExists()
            app.onNode(hasText("Da etapa", substring = true) and hasAnyAncestor(hasTestTag("required-delivery-p"))).assertIsDisplayed()
            app.activityRule.scenario.recreate()
            app.onNodeWithTag("required-delivery-q").performScrollTo().assertExists()
            save()
            val saved = store.load()
            assertEquals(listOf("q"), saved.stages.single().activities.last().requiredPurchaseIds)
            assertEquals(today.plusDays(3), ActivitySchedule(saved).period("s", "a")?.start)
            assertEquals(today.plusDays(6), ActivitySchedule(saved).period("s", "b")?.start)
            assertEquals(p.payments, saved.payments); assertEquals(p.scheduledPayments, saved.scheduledPayments)
            assertEquals(p.purchases, saved.purchases); assertEquals(Balance(p).total, Balance(saved).total)
            val backups = PortableBackup(DocumentFiles(app.activity)); val out = ByteArrayOutputStream()
            backups.write(out, saved); assertEquals(saved, backups.read(ByteArrayInputStream(out.toByteArray())))
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            val materials = app.onNodeWithTag("gantt-materials-toggle-s", useUnmergedTree = true)
            if (materials.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Lista fechada") click("gantt-materials-toggle-s")
            app.onNodeWithTag("gantt-stage-list").performScrollToIndex(0)
            app.onNodeWithTag("gantt-dependencies").assert(hasContentDescription("2 vínculos entrega/início", substring = true))
            screenshot("Gantt-Entrega-Mao-Obra-Celular-2.14.0.png")
            orient(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            screenshot("Gantt-Entrega-Mao-Obra-Paisagem-2.14.0.png")
            assertEquals(saved, store.load())
        } finally {
            app.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }; store.save(previous)
        }
    }

    @Test fun receiptEditingFromTheLinkedGanttReusesThePurchaseAndReleasesTheLaborForecast() {
        val store = ProjectStore(app.activity); val previous = store.load(); val p = example(true)
        try {
            store.save(p); app.activityRule.scenario.recreate(); gantt(true)
            click("gantt-materials-toggle-s"); scroll("gantt-delivery-p"); click("gantt-delivery-p")
            app.onNodeWithText("Recebido integralmente").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
            app.onNodeWithText("Recebido integralmente").assertIsOn(); save()
            val saved = store.load()
            assertEquals(today, saved.purchases.first().receivedDate)
            assertEquals(today, ActivitySchedule(saved).period("s", "a")?.start)
            assertEquals(today.plusDays(6), ActivitySchedule(saved).period("s", "b")?.start)
            assertEquals(p.stages, saved.stages); assertEquals(p.payments, saved.payments)
            assertEquals(p.scheduledPayments, saved.scheduledPayments); assertEquals(2, saved.purchases.size)
            assertEquals(CostPaymentCalendar(p).entries, CostPaymentCalendar(saved).entries)
            scroll("gantt-delivery-s-q"); click("gantt-delivery-s-q")
            app.onNodeWithText("Entrega e recebimento").assertIsDisplayed()
            assertEquals(saved, store.load())
        } finally { store.save(previous) }
    }

    @Test fun reportIncludesDeliveryLinksAndResolvedPeriodsWithoutMovingPaymentDates() {
        val p = example(true)
        val file = File(folder(), "Relatorio-Entrega-Mao-Obra-2.14.0.pdf")
        file.outputStream().use { FullReport.write(it, p, today) }
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            if (Build.VERSION.SDK_INT >= 35) {
                val texts = (0 until pdf.pageCount).map { index -> pdf.openPage(index).use { page -> page.textContents.joinToString(" ") { it.text } } }
                val all = texts.joinToString(" ").replace(Regex("\\s+"), " ")
                assertTrue(all.filterNot(Char::isWhitespace).contains("Entrega:Estruturametálica")); assertTrue(all.filterNot(Char::isWhitespace).contains("Entrega:Pedrasobmedida"))
                // A table cell can wrap its period onto two lines in the PDF.
                val period = GanttPeriod(today.plusDays(6), today.plusDays(7)).dates()
                assertTrue("Resolved activity period missing: $period", all.filterNot(Char::isWhitespace).contains(period.filterNot(Char::isWhitespace)))
                assertTrue(all.contains(today.plusDays(10).dateText()))
            }
        }
    }

    private fun selectDelivery(name: String) {
        app.onNodeWithTag("start-links-picker").performScrollTo().performClick()
        app.onNodeWithTag(if (name == "Estrutura metálica") "dependency-type-MATERIAL" else "dependency-type-SERVICE").performClick()
        app.onNodeWithTag("dependency-options").performScrollToNode(hasText(name))
        app.onNodeWithText(name).performClick()
        app.onNodeWithTag("dependency-apply").performClick()
    }
    private fun save() {
        app.onNodeWithText("Salvar").performSemanticsAction(SemanticsActions.OnClick) { it() }; app.waitForIdle()
    }
    private fun click(tag: String) = app.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun tab(label: String) = app.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun gantt(full: Boolean) { tab("Etapas"); tab("Gantt"); if (full) app.onNodeWithTag("gantt-full-screen").performScrollTo().performClick() }
    private fun scroll(tag: String) = app.onNodeWithTag("gantt-stage-list").performScrollToNode(hasTestTag(tag))
    private fun orient(request: Int, expected: Int) {
        app.activityRule.scenario.onActivity { it.requestedOrientation = request }
        app.waitUntil(10_000) { app.activity.resources.configuration.orientation == expected }; app.waitForIdle()
    }
    private fun folder() = File(app.activity.filesDir, "screenshots").apply { mkdirs() }
    private fun screenshot(name: String) {
        val bitmap = app.onNodeWithTag("full-screen-chart").captureToImage().asAndroidBitmap()
        File(folder(), name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
