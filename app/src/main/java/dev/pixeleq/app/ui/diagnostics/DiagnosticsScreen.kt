package dev.pixeleq.app.ui.diagnostics

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.pixeleq.app.audio.SessionDecision
import dev.pixeleq.app.domain.model.AppLanguage
import dev.pixeleq.app.domain.model.DumpChannel
import dev.pixeleq.app.domain.model.SessionStatus
import dev.pixeleq.app.ui.components.ExpressiveConnectedToggleRow
import dev.pixeleq.app.ui.components.SECTION_GROUP_GAP
import dev.pixeleq.app.ui.components.SEGMENTED_ITEM_GAP
import dev.pixeleq.app.ui.components.SectionHeader
import dev.pixeleq.app.ui.components.SegmentedActionRow
import dev.pixeleq.app.ui.components.SegmentedSwitchRow
import dev.pixeleq.app.ui.components.segmentedItemShape
import dev.pixeleq.app.ui.i18n.LocalStrings
import dev.pixeleq.app.ui.state.PixelEqUiState
import dev.pixeleq.app.ui.state.PixelEqViewModel
import dev.pixeleq.app.ui.theme.frostedChrome

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    state: PixelEqUiState,
    viewModel: PixelEqViewModel,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onBack: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hazeState = rememberHazeState()
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val isScrolled by remember {
        derivedStateOf { listState.canScrollBackward || scrollBehavior.state.overlappedFraction > 0.01f }
    }
    var appPickerOpen by remember { mutableStateOf(false) }
    var batteryExempt by remember {
        mutableStateOf(context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryExempt = context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.surface)
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) {
        DiagnosticsLazyBody(
            state = state,
            batteryExempt = batteryExempt,
            listState = listState,
            hazeState = hazeState,
            topPadding = statusTop + 68.dp,
            bottomPadding = navBottom + 24.dp,
            viewModel = viewModel,
            onRequestBatteryExemption = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                            .setData(Uri.parse("package:${context.packageName}"))
                    )
                }
            },
            onOpenAppPicker = { appPickerOpen = true },
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup
        )
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .frostedChrome(hazeState = hazeState, active = isScrolled, tintColor = cs.surfaceContainer)
        ) {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, strings.actionBack) } },
                title = { Text(strings.settingsAndDiagnostics, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = { IconButton(onClick = viewModel::syncAudioFlingerNow) { Icon(Icons.Rounded.Refresh, strings.actionRefresh) } }
            )
            if (isScrolled) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f))
        }
    }
    if (appPickerOpen) {
        AppExclusionPickerSheet(
            excludedPackages = state.settings.excludedPackages,
            onTogglePackage = { pkg, exclude ->
                viewModel.updateSettings { s ->
                    s.copy(excludedPackages = if (exclude) s.excludedPackages + pkg else s.excludedPackages - pkg)
                }
            },
            onDismiss = { appPickerOpen = false }
        )
    }
}

@Composable
private fun DiagnosticsLazyBody(
    state: PixelEqUiState,
    batteryExempt: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    hazeState: dev.chrisbanes.haze.HazeState,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    viewModel: PixelEqViewModel,
    onRequestBatteryExemption: () -> Unit,
    onOpenAppPicker: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val strings = LocalStrings.current
    val diag = state.diagnostics
    val shiz = state.shizukuStatus
    val channelName = when (diag.dumpChannel) {
        DumpChannel.DUMP_MEMFD -> "DUMP + memfd"
        DumpChannel.SHIZUKU_USER_SERVICE -> "Shizuku UserService (UID 2000)"
        DumpChannel.STANDARD_FALLBACK -> strings.channelPerSession
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().hazeSource(hazeState),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = bottomPadding)
    ) {
        item { SectionHeader(strings.settingsSectionGeneral) }
        item {
            GeneralSettingsGroup(state, batteryExempt, viewModel, onRequestBatteryExemption)
            Spacer(Modifier.height(SECTION_GROUP_GAP))
        }
        item { SectionHeader(strings.sectionExclusionsBackup) }
        item {
            ExclusionsAndBackupGroup(state.settings.excludedPackages.size, onOpenAppPicker, onExportBackup, onImportBackup)
            Spacer(Modifier.height(SECTION_GROUP_GAP))
        }
        item { SectionHeader(strings.sectionPrivileged) }
        item {
            PrivilegedAccessGroup(channelName, diag.dumpChannel, shiz, viewModel)
            Spacer(Modifier.height(SECTION_GROUP_GAP))
        }
        item { SectionHeader(strings.sectionHal) }
        item {
            HalDiagnosticsGroup(diag, viewModel)
            Spacer(Modifier.height(SECTION_GROUP_GAP))
        }
        if (diag.offloadWarningPackages.isNotEmpty()) {
            item { SectionHeader(strings.sectionOffloadWarn) }
            item {
                SegmentedActionRow(
                    0, 1, "Offload: ${diag.offloadWarningPackages.joinToString()}",
                    strings.offloadWarnSubtitle, Icons.Rounded.WarningAmber, emphasized = true,
                    onClick = viewModel::syncAudioFlingerNow
                )
                Spacer(Modifier.height(SECTION_GROUP_GAP))
            }
        }
        if (diag.controlLostSessions.isNotEmpty()) {
            item { SectionHeader(strings.sectionControlLost) }
            item {
                SegmentedActionRow(
                    0, 1, strings.controlLostTitle(diag.controlLostSessions.size),
                    strings.controlLostSubtitle, Icons.Rounded.WarningAmber, emphasized = true,
                    onClick = viewModel::syncAudioFlingerNow
                )
                Spacer(Modifier.height(SECTION_GROUP_GAP))
            }
        }
        item { SectionHeader(strings.sectionSessions(diag.sessions.size)) }
        if (diag.sessions.isEmpty()) {
            item {
                SegmentedActionRow(0, 1, strings.noActiveSessionsTitle, strings.noActiveSessionsSubtitle, onClick = viewModel::syncAudioFlingerNow)
            }
        } else {
            itemsIndexed(diag.sessions, key = { _, d -> "${d.threadName}_${d.sessionId}" }) { idx, dec ->
                SessionDiagnosticRow(idx, diag.sessions.size, dec)
                if (idx < diag.sessions.lastIndex) Spacer(Modifier.height(SEGMENTED_ITEM_GAP))
            }
        }
    }
}

@Composable
private fun GeneralSettingsGroup(
    state: PixelEqUiState,
    batteryExempt: Boolean,
    viewModel: PixelEqViewModel,
    onRequestBatteryExemption: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(SEGMENTED_ITEM_GAP)) {
        Surface(shape = segmentedItemShape(0, 5), color = cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(24.dp), tint = cs.primary)
                    Text(strings.languageTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ExpressiveConnectedToggleRow(
                    options = listOf(
                        AppLanguage.SYSTEM to strings.languageSystem,
                        AppLanguage.RU to strings.languageRu,
                        AppLanguage.EN to strings.languageEn
                    ),
                    selected = state.settings.language,
                    onSelect = { lang -> viewModel.updateSettings { it.copy(language = lang) } }
                )
            }
        }
        SegmentedSwitchRow(
            1, 5, strings.legacyModeTitle, strings.legacyModeSubtitle,
            Icons.Rounded.Tune, state.settings.legacyGlobalMixEnabled
        ) { v -> viewModel.updateSettings { it.copy(legacyGlobalMixEnabled = v) } }
        SegmentedActionRow(
            2, 5,
            title = if (batteryExempt) strings.batteryExemptDoneTitle else strings.batteryExemptPromptTitle,
            subtitle = if (batteryExempt) strings.batteryExemptDoneSubtitle else strings.batteryExemptPromptSubtitle,
            icon = Icons.Rounded.BatteryChargingFull,
            emphasized = !batteryExempt,
            onClick = { if (!batteryExempt) onRequestBatteryExemption() }
        )
        SegmentedSwitchRow(
            3, 5, strings.skipFastTitle, strings.skipFastSubtitle,
            Icons.Rounded.Speed, state.settings.skipFastTracks
        ) { v -> viewModel.updateSettings { it.copy(skipFastTracks = v) } }
        SegmentedSwitchRow(
            4, 5, strings.offloadFallbackTitle, strings.offloadFallbackSubtitle,
            Icons.Rounded.Memory, state.settings.offloadFallbackEnabled
        ) { v -> viewModel.updateSettings { it.copy(offloadFallbackEnabled = v) } }
    }
}

@Composable
private fun ExclusionsAndBackupGroup(
    excludedCount: Int,
    onOpenAppPicker: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(SEGMENTED_ITEM_GAP)) {
        SegmentedActionRow(
            index = 0, count = 3,
            title = strings.excludedAppsTitle,
            subtitle = if (excludedCount == 0) strings.excludedAppsNone else strings.excludedAppsCount(excludedCount),
            icon = Icons.Rounded.Apps,
            trailing = { Icon(Icons.Rounded.ChevronRight, null, modifier = Modifier.size(20.dp), tint = cs.onSurfaceVariant) },
            onClick = onOpenAppPicker
        )
        SegmentedActionRow(1, 3, strings.exportJsonTitle, strings.exportJsonSubtitle, Icons.Rounded.Upload, onClick = onExportBackup)
        SegmentedActionRow(2, 3, strings.importJsonTitle, strings.importJsonSubtitle, Icons.Rounded.Download, onClick = onImportBackup)
    }
}

@Composable
private fun PrivilegedAccessGroup(
    channelName: String,
    dumpChannel: DumpChannel,
    shiz: dev.pixeleq.app.shizuku.ShizukuStatus,
    viewModel: PixelEqViewModel
) {
    val strings = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(SEGMENTED_ITEM_GAP)) {
        SegmentedActionRow(
            index = 0, count = 2,
            title = channelName,
            subtitle = strings.shizukuStatusLine(shiz.binderAlive, shiz.permissionGranted, shiz.dumpPermissionGranted),
            icon = Icons.Rounded.VerifiedUser,
            emphasized = dumpChannel != DumpChannel.STANDARD_FALLBACK,
            onClick = viewModel::requestShizukuPermission
        )
        val dumpRowTitle = when {
            shiz.dumpPermissionGranted -> strings.dumpActiveTitle
            shiz.permissionGranted -> strings.dumpGrantTitle
            else -> strings.shizukuRequestTitle
        }
        val dumpRowSubtitle = shiz.lastError ?: if (shiz.dumpPermissionGranted) strings.dumpActiveSubtitle else strings.dumpHintSubtitle
        SegmentedActionRow(
            index = 1, count = 2,
            title = dumpRowTitle,
            subtitle = dumpRowSubtitle,
            icon = Icons.Rounded.Security,
            onClick = { if (shiz.permissionGranted) viewModel.grantDumpViaShizuku() else viewModel.requestShizukuPermission() }
        )
    }
}

@Composable
private fun HalDiagnosticsGroup(
    diag: dev.pixeleq.app.audio.EngineDiagnosticSnapshot,
    viewModel: PixelEqViewModel
) {
    val strings = LocalStrings.current
    val hal = diag.halCapabilities
    Column(verticalArrangement = Arrangement.spacedBy(SEGMENTED_ITEM_GAP)) {
        SegmentedActionRow(
            index = 0, count = 2,
            title = strings.halBandsTitle(hal.maxPreEqBands),
            subtitle = strings.halSession0Line(diag.session0ActiveOnThread),
            icon = Icons.Rounded.Memory,
            onClick = viewModel::reprobeHalCapabilities
        )
        SegmentedActionRow(
            index = 1, count = 2,
            title = strings.halReprobeTitle,
            subtitle = hal.buildFingerprint.ifBlank { strings.halReprobeFallback },
            icon = Icons.Rounded.Refresh,
            onClick = viewModel::reprobeHalCapabilities
        )
    }
}

@Composable
private fun SessionDiagnosticRow(index: Int, count: Int, dec: SessionDecision) {
    val cs = MaterialTheme.colorScheme
    val (pillText, pillBg, pillFg) = when (dec.status) {
        SessionStatus.ATTACHED_VERIFIED -> Triple("Verified", cs.primaryContainer, cs.onPrimaryContainer)
        SessionStatus.ATTACHED_UNVERIFIED -> Triple("Pending", cs.secondaryContainer, cs.onSecondaryContainer)
        SessionStatus.COVERED_BY_SESSION_0 -> Triple("Session 0", cs.tertiaryContainer, cs.onTertiaryContainer)
        SessionStatus.EXCLUDED_CALL_VOIP -> Triple("VoIP/Call", cs.surfaceContainerHighest, cs.onSurfaceVariant)
        SessionStatus.EXCLUDED_BLACKLIST -> Triple("Excluded", cs.surfaceContainerHighest, cs.onSurfaceVariant)
        SessionStatus.UNSUPPORTED_RAW_MMAP -> Triple("RAW/MMAP", cs.surfaceContainerHighest, cs.onSurfaceVariant)
        SessionStatus.OFFLOAD_LIMITED_BYPASSED -> Triple("Offload", cs.errorContainer, cs.onErrorContainer)
        SessionStatus.OFFLOAD_FALLBACK_ACTIVE -> Triple("Offload 10", cs.secondaryContainer, cs.onSecondaryContainer)
    }
    SegmentedActionRow(
        index = index,
        count = count,
        title = dec.packageName,
        subtitle = "${dec.threadName} • sid ${dec.sessionId} • ${dec.targetDeviceKey ?: "default"}" + if (dec.bypassDualRoute) " • dual" else "",
        icon = if (dec.status == SessionStatus.EXCLUDED_BLACKLIST) Icons.Rounded.Block else null,
        trailing = {
            Surface(shape = CircleShape, color = pillBg) {
                Text(pillText, style = MaterialTheme.typography.labelMedium, color = pillFg, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        },
        onClick = {}
    )
}
