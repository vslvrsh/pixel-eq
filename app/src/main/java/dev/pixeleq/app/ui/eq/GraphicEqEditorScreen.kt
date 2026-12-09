package dev.pixeleq.app.ui.eq

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.pixeleq.app.domain.dsp.IsoFrequencyGrid
import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import dev.pixeleq.app.ui.i18n.LocalStrings
import dev.pixeleq.app.ui.state.PixelEqUiState
import dev.pixeleq.app.ui.state.PixelEqViewModel
import dev.pixeleq.app.ui.theme.ApplyDialogWindowBlur
import dev.pixeleq.app.ui.theme.frostedChrome
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GraphicEqEditorScreen(
    state: PixelEqUiState,
    viewModel: PixelEqViewModel,
    onBack: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val hazeState = rememberHazeState()
    val eq = state.activeProfile.graphicEq
    val centers = remember { IsoFrequencyGrid.centerFrequenciesHz(EqBandMode.TEN) }
    val maxDb = EqGainRange.DB_12.maxDb
    var drawMode by remember { mutableStateOf(true) }
    var activeBandIdx by remember { mutableIntStateOf(-1) }
    var hasInteracted by remember { mutableStateOf(false) }
    var presetsMenuOpen by remember { mutableStateOf(false) }
    var saveDialogOpen by remember { mutableStateOf(false) }
    var presetDraftName by remember { mutableStateOf("") }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val deviceTitle = strings.deviceDisplayName(state.activeProfile.deviceKey, state.activeProfile.displayName)

    Box(modifier = Modifier.fillMaxSize().background(cs.surface)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .padding(top = statusTop + 64.dp, start = 16.dp, end = 16.dp, bottom = navBottom + 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActiveBandStatusLine(centers, eq.gainsDb, activeBandIdx, drawMode, hasInteracted, eq.activePresetName)
            Surface(
                modifier = Modifier.fillMaxWidth().weight(1f),
                shape = RoundedCornerShape(22.dp),
                color = cs.surfaceContainer
            ) {
                Box(modifier = Modifier.fillMaxSize().padding(bottom = 68.dp)) {
                    if (drawMode) {
                        DrawCurveEqCanvas(
                            centersHz = centers, gainsDb = eq.gainsDb, maxDb = maxDb, activeIndex = activeBandIdx,
                            onBandChange = { i, db -> hasInteracted = true; activeBandIdx = i; viewModel.updateGraphicBand(i, db) },
                            onBandStroke = { fIdx, fDb, tIdx, tDb -> hasInteracted = true; activeBandIdx = tIdx; viewModel.updateGraphicBandStroke(fIdx, fDb, tIdx, tDb) }
                        )
                    } else {
                        VerticalSliderStripEq(centers, eq.gainsDb, maxDb, activeBandIdx) { i, db ->
                            hasInteracted = true; activeBandIdx = i; viewModel.updateGraphicBand(i, db)
                        }
                    }
                }
            }
        }
        EqTopBar(deviceTitle, state.autoHeadroomDb, onBack, Modifier.align(Alignment.TopCenter))
        EqFloatingToolbar(
            hazeState = hazeState, drawMode = drawMode, presetsMenuOpen = presetsMenuOpen,
            state = state, viewModel = viewModel,
            onToggleMode = { drawMode = !drawMode },
            onPresetsMenu = { presetsMenuOpen = it },
            onOpenSave = { saveDialogOpen = true },
            onReset = { activeBandIdx = -1; viewModel.flattenGraphicEq() },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + 16.dp)
        )
    }
    if (saveDialogOpen) {
        SavePresetDialog(presetDraftName, { presetDraftName = it }, {
            viewModel.saveCurrentAsPreset(presetDraftName); presetDraftName = ""; saveDialogOpen = false
        }, { saveDialogOpen = false })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EqFloatingToolbar(
    hazeState: dev.chrisbanes.haze.HazeState,
    drawMode: Boolean,
    presetsMenuOpen: Boolean,
    state: PixelEqUiState,
    viewModel: PixelEqViewModel,
    onToggleMode: () -> Unit,
    onPresetsMenu: (Boolean) -> Unit,
    onOpenSave: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier
            .clip(FloatingToolbarDefaults.ContainerShape)
            .frostedChrome(hazeState = hazeState, active = true, tintColor = cs.surfaceContainerHighest)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.30f), FloatingToolbarDefaults.ContainerShape),
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(toolbarContainerColor = Color.Transparent)
    ) {
        FilledTonalIconButton(onClick = onToggleMode) {
            Icon(if (drawMode) Icons.Rounded.Draw else Icons.Rounded.Tune, contentDescription = null)
        }
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = onToggleMode) { Text(if (drawMode) strings.eqModeCurve else strings.eqModeSliders, maxLines = 1) }
        Spacer(Modifier.width(4.dp))
        Box {
            IconButton(onClick = { onPresetsMenu(true) }) { Icon(Icons.Rounded.BookmarkAdd, strings.eqPresets) }
            DropdownMenu(expanded = presetsMenuOpen, onDismissRequest = { onPresetsMenu(false) }) {
                DropdownMenuItem(text = { Text(strings.eqSaveCurrentCurve) }, onClick = { onPresetsMenu(false); onOpenSave() })
                BuiltInEqPresets.all(EqBandMode.TEN).forEach { (label, gains) ->
                    DropdownMenuItem(text = { Text("${strings.eqBuiltinPrefix}: $label") }, onClick = { viewModel.updateAllGraphicBands(gains, label); onPresetsMenu(false) })
                }
                state.customPresets.forEach { preset ->
                    DropdownMenuItem(text = { Text("${strings.eqMyPresetPrefix}: ${preset.name}") }, onClick = { viewModel.applyCustomPreset(preset); onPresetsMenu(false) })
                }
            }
        }
        IconButton(onClick = onReset) { Icon(Icons.Rounded.RestartAlt, contentDescription = strings.eqResetFlat) }
    }
}

@Composable
private fun SavePresetDialog(name: String, onNameChange: (String) -> Unit, onSave: () -> Unit, onDismiss: () -> Unit) {
    val strings = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ApplyDialogWindowBlur(); Text(strings.eqSaveDialogTitle) },
        text = { OutlinedTextField(name, onNameChange, singleLine = true, label = { Text(strings.eqPresetNameLabel) }) },
        confirmButton = { TextButton(onClick = onSave) { Text(strings.actionSave) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.actionCancel) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqTopBar(deviceName: String, headroomDb: Float, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    TopAppBar(
        modifier = modifier,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surface),
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, strings.actionBack) } },
        title = {
            Column {
                Text(strings.eqEditorTitle, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(strings.eqEditorSubtitle(deviceName), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        actions = {
            val cleanHeadroom = if (abs(headroomDb) < 0.05f) 0f else headroomDb
            Surface(shape = CircleShape, color = cs.surfaceContainerHigh, modifier = Modifier.padding(end = 12.dp)) {
                Text(
                    text = strings.eqPreampPill("%.1f".format(Locale.US, cleanHeadroom)),
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    )
}

@Composable
private fun ActiveBandStatusLine(
    centers: FloatArray,
    gains: List<Float>,
    activeIdx: Int,
    drawMode: Boolean,
    hasInteracted: Boolean,
    presetName: String?
) {
    val cs = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    when {
        activeIdx in centers.indices && activeIdx in gains.indices -> {
            Text(
                text = "${IsoFrequencyGrid.formatFrequencyLabel(centers[activeIdx])} ${strings.hzUnit}  →  ${"%+.1f".format(Locale.US, gains[activeIdx])} ${strings.dbUnit}",
                style = MaterialTheme.typography.labelLarge,
                color = cs.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        !hasInteracted -> {
            val hint = (presetName?.let { "${strings.eqPresetPrefix}: $it • " } ?: "") +
                if (drawMode) strings.eqDrawHint else strings.eqSlidersHint
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        presetName != null -> {
            Text(
                text = "${strings.eqPresetPrefix}: $presetName",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
