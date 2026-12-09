package dev.pixeleq.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pixeleq.app.audio.DspForegroundService
import dev.pixeleq.app.audio.PixelEqRuntime
import dev.pixeleq.app.ui.autoeq.AutoEqPickerSheet
import dev.pixeleq.app.ui.diagnostics.DiagnosticsScreen
import dev.pixeleq.app.ui.eq.GraphicEqEditorScreen
import dev.pixeleq.app.ui.i18n.ProvidePixelEqStrings
import dev.pixeleq.app.ui.main.MainScreen
import dev.pixeleq.app.ui.state.PixelEqViewModel
import dev.pixeleq.app.ui.theme.PixelEqTheme

private enum class AppRoute { MAIN, EQ_EDITOR, DIAGNOSTICS }

class MainActivity : ComponentActivity() {
    private val viewModel: PixelEqViewModel by viewModels {
        PixelEqViewModel.Factory(PixelEqRuntime.get(applicationContext))
    }

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { DspForegroundService.start(this, DspForegroundService.ACTION_SYNC_NOW) }

    private val importAutoEqLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val name = uri.lastPathSegment?.substringAfterLast('/')?.removeSuffix(".txt") ?: "AutoEq .txt"
            viewModel.importAutoEqText(name, text)
        }
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(viewModel.exportBackupJson()) }
        }
    }

    private val importBackupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            viewModel.importBackupJson(raw)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNeededRuntimePermissions()
        DspForegroundService.start(this)

        setContent {
            PixelEqTheme {
                PixelEqRootHost(
                    viewModel = viewModel,
                    onImportAutoEqTxt = { importAutoEqLauncher.launch(arrayOf("text/plain", "*/*")) },
                    onExportBackup = { exportBackupLauncher.launch("pixeleq-backup.json") },
                    onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) }
                )
            }
        }
    }

    private fun requestNeededRuntimePermissions() {
        val needed = listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.BLUETOOTH_CONNECT)
            .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PixelEqRootHost(
    viewModel: PixelEqViewModel,
    onImportAutoEqTxt: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var route by remember { mutableStateOf(AppRoute.MAIN) }
    var autoEqSheetOpen by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val motion = MaterialTheme.motionScheme

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    BackHandler(enabled = route != AppRoute.MAIN) {
        route = AppRoute.MAIN
    }

    ProvidePixelEqStrings(language = state.settings.language) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = route,
                transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
                label = "rootNav"
            ) { target ->
                when (target) {
                    AppRoute.MAIN -> MainScreen(
                        state = state,
                        viewModel = viewModel,
                        onOpenEqEditor = { route = AppRoute.EQ_EDITOR },
                        onOpenAutoEqPicker = { autoEqSheetOpen = true },
                        onOpenDiagnostics = { route = AppRoute.DIAGNOSTICS }
                    )
                    AppRoute.EQ_EDITOR -> GraphicEqEditorScreen(
                        state = state,
                        viewModel = viewModel,
                        onBack = { route = AppRoute.MAIN }
                    )
                    AppRoute.DIAGNOSTICS -> DiagnosticsScreen(
                        state = state,
                        viewModel = viewModel,
                        onExportBackup = onExportBackup,
                        onImportBackup = onImportBackup,
                        onBack = { route = AppRoute.MAIN }
                    )
                }
            }

            if (autoEqSheetOpen) {
                AutoEqPickerSheet(
                    entries = state.autoEqCatalog,
                    isSyncing = state.isCatalogSyncing,
                    onSelect = viewModel::selectAutoEqEntry,
                    onSyncOnline = viewModel::syncAutoEqCatalog,
                    onRequestImportTxt = onImportAutoEqTxt,
                    onDismiss = { autoEqSheetOpen = false }
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
            )
        }
    }
}
