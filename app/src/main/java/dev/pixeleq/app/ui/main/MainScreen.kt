package dev.pixeleq.app.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.pixeleq.app.domain.model.BassTunerMode
import dev.pixeleq.app.domain.model.DeviceProfile
import dev.pixeleq.app.ui.components.AttenuationSlider
import dev.pixeleq.app.ui.components.BipolarBalanceSlider
import dev.pixeleq.app.ui.components.ExpressiveConnectedToggleRow
import dev.pixeleq.app.ui.components.ExpressiveLabeledSlider
import dev.pixeleq.app.ui.components.SECTION_GROUP_GAP
import dev.pixeleq.app.ui.components.SEGMENTED_ITEM_GAP
import dev.pixeleq.app.ui.components.SectionHeader
import dev.pixeleq.app.ui.components.SegmentedExpandableRow
import dev.pixeleq.app.ui.components.SegmentedNavigationSwitchRow
import dev.pixeleq.app.ui.i18n.LocalStrings
import dev.pixeleq.app.ui.state.PixelEqUiState
import dev.pixeleq.app.ui.state.PixelEqViewModel
import dev.pixeleq.app.ui.theme.frostedChrome
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainScreen(
    state: PixelEqUiState,
    viewModel: PixelEqViewModel,
    onOpenEqEditor: () -> Unit,
    onOpenAutoEqPicker: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val strings = LocalStrings.current
    val hazeState = rememberHazeState()
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val isScrolled by remember {
        derivedStateOf { listState.canScrollBackward || scrollBehavior.state.overlappedFraction > 0.01f }
    }
    var expandedKey by remember { mutableStateOf<String?>(null) }
    var profileMenuOpen by remember { mutableStateOf(false) }

    val profile = state.activeProfile
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listAlpha by animateFloatAsState(
        targetValue = if (state.settings.masterEnabled) 1f else 0.55f,
        animationSpec = motion.defaultEffectsSpec(),
        label = "bypassDim"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.surface)
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .graphicsLayer { alpha = listAlpha },
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = statusBarTop + 72.dp,
                bottom = navBottom + 116.dp
            )
        ) {
            item { SectionHeader(strings.sectionEqualization) }
            item {
                EqualizationSectionGroup(
                    profile = profile,
                    expandedKey = expandedKey,
                    onSetExpanded = { expandedKey = it },
                    viewModel = viewModel,
                    onOpenAutoEqPicker = onOpenAutoEqPicker,
                    onOpenEqEditor = onOpenEqEditor
                )
                Spacer(Modifier.height(SECTION_GROUP_GAP))
            }
            item { SectionHeader(strings.sectionGainDynamics) }
            item {
                GainDynamicsSectionGroup(
                    profile = profile,
                    autoHeadroomDb = state.autoHeadroomDb,
                    expandedKey = expandedKey,
                    onSetExpanded = { expandedKey = it },
                    viewModel = viewModel
                )
            }
        }

        MainTopBar(
            hazeState = hazeState,
            isScrolled = isScrolled,
            scrollBehavior = scrollBehavior,
            profile = profile,
            isActiveDevice = state.isEditingActiveDevice,
            allProfiles = state.allProfiles,
            menuOpen = profileMenuOpen,
            onMenuOpenChange = { profileMenuOpen = it },
            onSelectDevice = viewModel::selectDeviceForEditing,
            onOpenDiagnostics = onOpenDiagnostics,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        MasterPowerDock(
            hazeState = hazeState,
            enabled = state.settings.masterEnabled,
            onToggle = { viewModel.toggleMaster() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBottom + 16.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTopBar(
    hazeState: HazeState,
    isScrolled: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    profile: DeviceProfile,
    isActiveDevice: Boolean,
    allProfiles: List<DeviceProfile>,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onSelectDevice: (String?) -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val deviceTitle = strings.deviceDisplayName(profile.deviceKey, profile.displayName)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .frostedChrome(hazeState = hazeState, active = isScrolled, tintColor = cs.surfaceContainer)
    ) {
        TopAppBar(
            scrollBehavior = scrollBehavior,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent
            ),
            title = {
                Box {
                    Column(modifier = Modifier.clickable { onMenuOpenChange(true) }) {
                        Text("PixelEQ", style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (isActiveDevice) deviceTitle else "$deviceTitle (${strings.profileSuffix})",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                        }
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpenChange(false) }) {
                        DropdownMenuItem(text = { Text(strings.autoActiveDevice) }, onClick = { onSelectDevice(null); onMenuOpenChange(false) })
                        allProfiles.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(strings.deviceDisplayName(p.deviceKey, p.displayName)) },
                                onClick = { onSelectDevice(p.deviceKey); onMenuOpenChange(false) }
                            )
                        }
                    }
                }
            },
            actions = {
                IconButton(onClick = onOpenDiagnostics) {
                    Icon(Icons.Rounded.Settings, contentDescription = strings.settingsAndDiagnostics)
                }
            }
        )
        if (isScrolled) {
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MasterPowerDock(
    hazeState: HazeState,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val strings = LocalStrings.current
    val buttonRadius by animateDpAsState(
        targetValue = if (enabled) 16.dp else 28.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "powerBtnR"
    )
    val dockRadius by animateDpAsState(
        targetValue = if (enabled) 22.dp else 34.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "powerDockR"
    )
    val containerColor by animateColorAsState(
        targetValue = if (enabled) cs.primary else cs.surfaceContainerHigh,
        animationSpec = motion.defaultEffectsSpec(),
        label = "powerBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (enabled) cs.onPrimary else cs.onSurface,
        animationSpec = motion.defaultEffectsSpec(),
        label = "powerFg"
    )
    val dockShape = RoundedCornerShape(dockRadius)
    Box(
        modifier = modifier
            .clip(dockShape)
            .frostedChrome(hazeState = hazeState, active = true, tintColor = cs.surfaceContainer)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.30f), dockShape)
            .padding(6.dp)
    ) {
        Surface(
            onClick = onToggle,
            shape = RoundedCornerShape(buttonRadius),
            color = containerColor,
            contentColor = contentColor
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(22.dp))
                Text(
                    text = if (enabled) strings.powerActive else strings.powerOff,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EqualizationSectionGroup(
    profile: DeviceProfile,
    expandedKey: String?,
    onSetExpanded: (String?) -> Unit,
    viewModel: PixelEqViewModel,
    onOpenAutoEqPicker: () -> Unit,
    onOpenEqEditor: () -> Unit
) {
    val strings = LocalStrings.current
    val eq = profile.graphicEq
    val b = profile.bassTuner
    val hasAutoEqProfile = !profile.autoEq.rawSpec.isNullOrBlank()
    val bassModeLabel = strings.bassModeLabel(b.mode)
    Column(verticalArrangement = Arrangement.spacedBy(SEGMENTED_ITEM_GAP)) {
        SegmentedExpandableRow(
            index = 0, count = 3,
            title = strings.autoEqTitle,
            subtitle = profile.autoEq.presetName ?: strings.autoEqNotSelected,
            icon = Icons.Rounded.AutoFixHigh,
            enabled = profile.autoEq.enabled,
            expanded = expandedKey == "autoeq",
            onToggleEnabled = { on -> viewModel.mutateProfile { it.copy(autoEq = it.autoEq.copy(enabled = on)) } },
            onToggleExpanded = { onSetExpanded(if (expandedKey == "autoeq") null else "autoeq") }
        ) {
            FilledTonalButton(onClick = onOpenAutoEqPicker, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Search, null); Spacer(Modifier.width(8.dp))
                Text(profile.autoEq.presetName ?: strings.autoEqChooseOrImport, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ExpressiveLabeledSlider(
                label = strings.autoEqStrength,
                valueText = "${(profile.autoEq.strength * 100f).roundToInt()}%",
                value = profile.autoEq.strength,
                valueRange = 0f..1f,
                enabled = hasAutoEqProfile
            ) { v -> viewModel.mutateProfile(debouncedPersist = true) { it.copy(autoEq = it.autoEq.copy(strength = v)) } }
            if (!hasAutoEqProfile) {
                Text(
                    text = strings.autoEqLoadProfileHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        SegmentedNavigationSwitchRow(
            index = 1, count = 3,
            title = strings.graphicEqTitle,
            subtitle = strings.graphicEqSubtitleBase + (eq.activePresetName?.let { " • $it" } ?: ""),
            icon = Icons.Rounded.Equalizer,
            enabled = eq.enabled,
            onToggleEnabled = { on -> viewModel.mutateProfile { it.copy(graphicEq = it.graphicEq.copy(enabled = on)) } },
            onNavigate = onOpenEqEditor
        )
        SegmentedExpandableRow(
            index = 2, count = 3,
            title = strings.bassTunerTitle,
            subtitle = "$bassModeLabel • ${b.cutoffHz.toInt()} ${strings.hzUnit} • +${"%.1f".format(Locale.US, b.boostDb)} ${strings.dbUnit}",
            icon = Icons.Rounded.GraphicEq,
            enabled = b.enabled,
            expanded = expandedKey == "bass",
            onToggleEnabled = { viewModel.updateBassTuner(enabled = it) },
            onToggleExpanded = { onSetExpanded(if (expandedKey == "bass") null else "bass") }
        ) {
            ExpressiveConnectedToggleRow(
                options = listOf(
                    BassTunerMode.NATURAL to strings.bassNatural,
                    BassTunerMode.PUNCHY to strings.bassPunchy,
                    BassTunerMode.SUSTAIN to strings.bassSustain
                ),
                selected = b.mode,
                onSelect = { viewModel.updateBassTuner(mode = it) }
            )
            ExpressiveLabeledSlider(strings.bassCutoff, "${b.cutoffHz.toInt()} ${strings.hzUnit}", b.cutoffHz, 50f..250f) {
                viewModel.updateBassTuner(cutoffHz = it)
            }
            ExpressiveLabeledSlider(strings.bassGain, "+${"%.1f".format(Locale.US, b.boostDb)} ${strings.dbUnit}", b.boostDb, 0f..12f) {
                viewModel.updateBassTuner(boostDb = it)
            }
        }
    }
}

@Composable
private fun GainDynamicsSectionGroup(
    profile: DeviceProfile,
    autoHeadroomDb: Float,
    expandedKey: String?,
    onSetExpanded: (String?) -> Unit,
    viewModel: PixelEqViewModel
) {
    val strings = LocalStrings.current
    val lim = profile.limiter
    val cleanAuto = if (abs(autoHeadroomDb) < 0.05f) 0f else autoHeadroomDb
    val cleanManual = if (abs(profile.manualPreGainDb) < 0.05f) 0f else profile.manualPreGainDb
    val autoFormatted = "%.1f".format(Locale.US, cleanAuto)
    val manualFormatted = "%.1f".format(Locale.US, cleanManual)
    val attenSubtitle = buildString {
        append(if (profile.autoHeadroomEnabled) strings.attenuatorAutoOn(autoFormatted) else strings.attenuatorAutoOff)
        if (cleanManual < -0.05f) append(strings.attenuatorManualSuffix(manualFormatted))
    }
    Column(verticalArrangement = Arrangement.spacedBy(SEGMENTED_ITEM_GAP)) {
        SegmentedExpandableRow(
            index = 0, count = 3,
            title = strings.attenuatorTitle,
            subtitle = attenSubtitle,
            icon = Icons.Rounded.Tune,
            enabled = profile.autoHeadroomEnabled || cleanManual < -0.05f,
            expanded = expandedKey == "attenuator",
            onToggleEnabled = { on -> viewModel.updateAttenuator(autoHeadroomEnabled = on) },
            onToggleExpanded = { onSetExpanded(if (expandedKey == "attenuator") null else "attenuator") }
        ) {
            Text(
                text = strings.attenuatorHelp(autoFormatted),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AttenuationSlider(
                label = strings.attenuatorExtraLabel,
                valueText = "$manualFormatted ${strings.dbUnit}",
                attenuationDb = profile.manualPreGainDb,
                maxAttenuationDb = 12f
            ) { v -> viewModel.updateAttenuator(manualAttenuationDb = v) }
        }
        SegmentedExpandableRow(
            index = 1, count = 3,
            title = strings.limiterTitle,
            subtitle = strings.limiterSubtitle("%.1f".format(Locale.US, lim.thresholdDb), lim.releaseMs.toInt()),
            icon = Icons.Rounded.Shield,
            enabled = lim.enabled,
            expanded = expandedKey == "limiter",
            onToggleEnabled = { on -> viewModel.updateLimiter(enabled = on) },
            onToggleExpanded = { onSetExpanded(if (expandedKey == "limiter") null else "limiter") }
        ) {
            ExpressiveLabeledSlider(
                strings.limiterThreshold, "${"%.1f".format(Locale.US, lim.thresholdDb)} ${strings.dbUnit}",
                lim.thresholdDb, -6f..-0.1f
            ) { v -> viewModel.updateLimiter(thresholdDb = v) }
            ExpressiveLabeledSlider(
                strings.limiterRelease, "${lim.releaseMs.toInt()} ${strings.msUnit}",
                lim.releaseMs, 20f..300f
            ) { v -> viewModel.updateLimiter(releaseMs = v) }
        }
        SegmentedExpandableRow(
            index = 2, count = 3,
            title = strings.balanceTitle,
            subtitle = when {
                profile.channelBalanceDb < -0.1f -> strings.balanceLeft("%.1f".format(Locale.US, -profile.channelBalanceDb))
                profile.channelBalanceDb > 0.1f -> strings.balanceRight("%.1f".format(Locale.US, profile.channelBalanceDb))
                else -> strings.balanceCenter
            },
            icon = Icons.Rounded.Balance,
            enabled = abs(profile.channelBalanceDb) > 0.05f,
            expanded = expandedKey == "balance",
            onToggleEnabled = { on -> if (!on) viewModel.mutateProfile { it.copy(channelBalanceDb = 0f) } },
            onToggleExpanded = { onSetExpanded(if (expandedKey == "balance") null else "balance") }
        ) {
            val balText = if (abs(profile.channelBalanceDb) < 0.05f) {
                "0.0 ${strings.dbUnit}"
            } else "${"%+.1f".format(Locale.US, profile.channelBalanceDb)} ${strings.dbUnit}"
            BipolarBalanceSlider(
                label = strings.balanceSliderLabel,
                valueText = balText,
                value = profile.channelBalanceDb,
                maxAbsDb = 12f
            ) { v -> viewModel.mutateProfile(debouncedPersist = true) { it.copy(channelBalanceDb = v) } }
        }
    }
}
