package br.com.obracontrol

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private lateinit var store: ProjectStore
    private lateinit var documents: DocumentFiles
    private lateinit var backups: PortableBackup
    private var project by mutableStateOf(Project())
    private var loadFailed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(Color.White.toArgb(), Navy.toArgb()))
        store = ProjectStore(this)
        documents = DocumentFiles(applicationContext)
        backups = PortableBackup(documents)
        runCatching(store::load).onSuccess {
            project = it
            documents.removeOldDrafts(it)
        }.onFailure { loadFailed = true }
        setContent { ObraTheme { Screen() } }
    }

    private fun save(updated: Project) {
        check(!loadFailed) { "Restaure um backup válido antes de editar a obra." }
        updated.validate()
        updated.documentAttachments().forEach(documents::requireFile)
        store.save(updated)
        project = updated
    }

    @Composable
    private fun Screen() {
        var tab by rememberSaveable { mutableStateOf(Section.DASHBOARD.name) }
        var history by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
        val route = history.lastOrNull().orEmpty()
        var pendingRestore by remember { mutableStateOf<Project?>(null) }
        var confirmReplace by remember { mutableStateOf(false) }
        var activeFileOperation by remember { mutableStateOf(false) }
        var exportedPdf by rememberSaveable { mutableStateOf<String?>(null) }
        var pendingPdfLayout by rememberSaveable { mutableStateOf(ReportLayout.COMPACT.name) }
        val snackbar = remember { SnackbarHostState() }
        val listState = rememberSaveableStateHolder()
        val scope = rememberCoroutineScope()
        val balance = remember(project) { Balance(project) }
        val today by produceState(initialValue = LocalDate.now()) {
            while (true) {
                value = LocalDate.now()
                delay(60_000)
            }
        }
        val agenda = remember(project, balance, today) { WorkAgenda(project, balance, today) }
        val section = Section.valueOf(tab)

        fun runFileOperation(operation: suspend () -> String?) {
            if (activeFileOperation) return
            activeFileOperation = true
            scope.launch {
                val outcome = try {
                    operation()
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: IllegalArgumentException) {
                    failure.message ?: "Confira o arquivo e tente novamente."
                } catch (_: Exception) {
                    "Não foi possível processar o arquivo. Confira o formato e o acesso."
                } finally {
                    activeFileOperation = false
                }
                outcome?.let { snackbar.showSnackbar(it) }
            }
        }

        val makePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
            if (uri != null) {
                val snapshot = project
                val layout = ReportLayout.valueOf(pendingPdfLayout)
                runFileOperation {
                    withContext(Dispatchers.IO) {
                        contentResolver.openOutputStream(uri, "wt")?.use { FullReport.write(it, snapshot, layout = layout) }
                            ?: throw IOException("Sem acesso ao PDF")
                    }
                    exportedPdf = uri.toString()
                    "Relatório PDF salvo."
                }
            }
        }
        val makeBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri != null) {
                val snapshot = project
                runFileOperation {
                    withContext(Dispatchers.IO) {
                        contentResolver.openOutputStream(uri, "wt")?.use { backups.write(it, snapshot) }
                            ?: throw IOException("Sem acesso ao backup")
                    }
                    "Backup com anexos salvo."
                }
            }
        }
        val readProject = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runFileOperation {
                    pendingRestore = withContext(Dispatchers.IO) {
                        contentResolver.openInputStream(uri)?.use(backups::read)
                            ?: throw IOException("Sem acesso ao backup")
                    }
                    confirmReplace = false
                    null
                }
            }
        }
        val openRestore = { readProject.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/json", "text/plain", "application/octet-stream")) }

        fun navigate(destination: String) { if (history.lastOrNull() != destination) history = ArrayList(history + destination) }
        fun goBack() { if (history.isNotEmpty()) history = ArrayList(history.dropLast(1)) }
        fun openLine(order: String, line: String) {
            history = ArrayList(history.dropLast(1) + listOf("compra/$order", "linha/$order/$line"))
        }
        BackHandler(route.isNotEmpty() && !activeFileOperation) { goBack() }
        pendingRestore?.let { backup ->
            val existing = !loadFailed && project.hasWork()
            val same = existing && project.isSameWork(backup)
            val details = "${backup.stages.size} etapas, ${backup.purchases.size} compras, ${backup.payments.size} pagamentos, ${backup.scheduledPayments.size} vencimentos programados, ${backup.workPlans.size} planejamentos, ${backup.diaryEntries.size} registros no diário e ${backup.documentAttachments().size} anexos."
            fun finishImport(merge: Boolean) {
                runFileOperation {
                    val result = if (merge) project.mergeFrom(backup) else ProjectImport(backup, 0)
                    result.project.validate()
                    result.project.documentAttachments().forEach(documents::requireFile)
                    store.save(result.project)
                    project = result.project
                    pendingRestore = null
                    confirmReplace = false
                    loadFailed = false
                    exportedPdf = null
                    history = arrayListOf()
                    listState.removeState("agenda")
                    listState.removeState("etapas")
                    listState.removeState("compras")
                    listState.removeState("pagamentos")
                    tab = Section.DASHBOARD.name
                    if (!merge) "Obra importada."
                    else if (result.added == 0) "Cadastro conferido. Nenhum lançamento duplicado."
                    else "Importação concluída. ${result.added} registros ou anexos adicionados."
                }
            }
            AlertDialog(
                onDismissRequest = { if (!activeFileOperation) { pendingRestore = null; confirmReplace = false } },
                title = { Text(if (confirmReplace) "Substituir a obra atual?" else "Importar ${backup.name}?") },
                text = {
                    Text(when {
                        confirmReplace -> "Os registros e anexos do cadastro atual serão substituídos pelos deste arquivo."
                        same -> "$details Você pode acrescentar os registros e anexos que faltam e manter suas edições."
                        existing -> "$details Este arquivo pertence a outra obra. A substituição troca o cadastro atual."
                        else -> details
                    })
                },
                confirmButton = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(enabled = !activeFileOperation, onClick = {
                            when {
                                confirmReplace || !existing -> finishImport(merge = false)
                                same -> finishImport(merge = true)
                                else -> confirmReplace = true
                            }
                        }) { Text(if (confirmReplace) "Confirmar substituição" else if (same) "Mesclar lançamentos" else if (existing) "Substituir obra" else "Importar") }
                        if (same && !confirmReplace) TextButton(enabled = !activeFileOperation, onClick = { confirmReplace = true }) {
                            Text("Substituir obra")
                        }
                    }
                },
                dismissButton = { TextButton(enabled = !activeFileOperation, onClick = { pendingRestore = null; confirmReplace = false }) { Text("Cancelar") } },
            )
        }

        val editor = route.isNotEmpty()
        Scaffold(
            containerColor = Mist,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Box(Modifier.background(Color.White).statusBarsPadding()) {
                    ObraHeader(
                        title = if (editor) editorTitle(route) else "ObraControl",
                        subtitle = if (editor) project.name else section.title,
                        onBack = if (editor) ::goBack else null,
                        onSettings = if (!editor && !loadFailed) ({ navigate("obra") }) else null,
                    )
                }
            },
            bottomBar = {
                if (!editor && !loadFailed) ObraNavigation(section) { tab = it.name }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { inset ->
            Column(Modifier.fillMaxSize().padding(inset).imePadding()) {
                if (loadFailed) {
                    RecoveryScreen(openRestore)
                } else if (route == "agenda") {
                    listState.SaveableStateProvider("agenda") { AgendaScreen(agenda, ::navigate) }
                } else if (editor) {
                    EditorScreen(route, project, balance, ::save, ::navigate, ::goBack, ::openLine)
                } else when (section) {
                    Section.DASHBOARD -> Dashboard(project, balance, agenda, { navigate("obra") }, { navigate("pendencias") }, openRestore,
                        { navigate("agenda") }, { navigate("diario") }, { navigate("planejamento") })
                    Section.STAGES -> listState.SaveableStateProvider("etapas") {
                        StageList(project, balance, today, { navigate("etapa/nova") }, { navigate("etapa/$it") },
                            { kind, target -> navigate("pagamento/novo/${kind.name}/$target/saldo") }, { save(project.copy(ganttScale = it)) },
                            { kind, target -> navigate("custo/${kind.name}/$target") }, { kind, target -> navigate("revisar-pago/${kind.name}/$target") }, ::navigate)
                    }
                    Section.PURCHASES -> listState.SaveableStateProvider("compras") {
                        PurchaseTableScreen(project, balance, today, { navigate("compra/nova") }, { navigate("compra/$it") },
                            { kind, target -> navigate("pagamento/novo/${kind.name}/$target/saldo") }, { navigate("condicao/$it") },
                            { kind, target -> navigate("revisar-pago/${kind.name}/$target") }, ::save, { navigate("parcelas/$it") })
                    }
                    Section.PAYMENTS -> listState.SaveableStateProvider("pagamentos") {
                        PaymentTableScreen(project, balance, today, { navigate("pagamento/novo") }, { navigate("pagamento/$it") },
                            { kind, target -> navigate("pagamento/novo/${kind.name}/$target") },
                            { kind, target -> navigate(if (kind == CostKind.LABOR) "etapa/$target" else "compra/$target") },
                            { kind, target -> navigate("pagamento/novo/${kind.name}/$target/saldo") },
                            { kind, target -> navigate("custo/${kind.name}/$target") },
                            { kind, target -> navigate(if (kind == CostKind.LABOR) "programacao/LABOR/$target" else "condicao/$target") },
                            { kind, target -> navigate("revisar-pago/${kind.name}/$target") }, ::save, { navigate("parcelas/$it") }, { navigate("conferir-pagamentos") })
                    }
                    Section.REPORT -> ExportScreen(
                        activeFileOperation,
                        { layout -> pendingPdfLayout = layout.name; makePdf.launch("ObraControl_Relatorio_${layout.label}.pdf") },
                        exportedPdf?.let { last ->
                            {
                                try {
                                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(last), "application/pdf")
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                } catch (_: ActivityNotFoundException) {
                                    scope.launch { snackbar.showSnackbar("Abra o arquivo salvo com um leitor de PDF.") }
                                } catch (_: SecurityException) {
                                    scope.launch { snackbar.showSnackbar("Abra o PDF pela pasta em que foi salvo.") }
                                }
                                Unit
                            }
                        },
                        { makeBackup.launch("ObraControl_Backup.zip") },
                        openRestore,
                        project.ganttScale, { save(project.copy(ganttScale = it)) },
                    )
                }
            }
        }
    }
}

private fun editorTitle(route: String): String = when (route.substringBefore('/')) {
    "mao-obra" -> "Mão de obra da etapa"
    "atividade" -> "Atividade de mão de obra"
    "atividades-novas" -> "Adicionar atividades"
    "materiais-etapa" -> "Materiais da etapa"
    "entrega" -> "Entrega e recebimento"
    "vinculos" -> "Vínculos do cronograma"
    "conferir-pagamentos" -> "Conferência dos pagamentos"
    "parcelas" -> "Parcelas da compra"
    "planejamento" -> "Planejamento e orçamento"
    "obra" -> "Dados da obra"
    "agenda" -> "Agenda"
    "diario" -> "Diário"
    "registro" -> "Registro de obra"
    "etapa" -> "Etapa da obra"
    "compra" -> "Ficha da compra"
    "linha" -> "Item da compra"
    "pagamento" -> "Pagamento"
    "custo" -> "Detalhes do custo"
    "programacao" -> "Programação de pagamentos"
    "condicao" -> "Cartão e parcelamento"
    "revisar-pago" -> "Revisão do pago efetivo"
    "pendencia" -> "Editar pendência"
    "pendencias" -> "Pendências"
    else -> "ObraControl"
}
