package dev.pixeleq.app.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.pixeleq.app.audio.DspForegroundService
import dev.pixeleq.app.audio.EngineDiagnosticSnapshot
import dev.pixeleq.app.audio.PixelEqContainer
import dev.pixeleq.app.data.AutoEqEntry
import dev.pixeleq.app.data.CustomEqPreset
import dev.pixeleq.app.domain.dsp.AutoEqParserAndResampler
import dev.pixeleq.app.domain.dsp.IsoFrequencyGrid
import dev.pixeleq.app.domain.model.AppSettings
import dev.pixeleq.app.domain.model.BassTunerMode
import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.DeviceProfile
import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import dev.pixeleq.app.shizuku.ShizukuStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

object PixelEqProfileMutator {
    fun switchBandMode(profile: DeviceProfile, mode: EqBandMode): DeviceProfile {
        val safeMode = EqBandMode.TEN
        val eq = profile.graphicEq
        if (eq.bandMode == safeMode && eq.gainsDb.size == safeMode.count) return profile
        val srcCenters = IsoFrequencyGrid.centerFrequenciesHz(eq.bandMode)
        val interpolated = IsoFrequencyGrid.interpolateGains(srcCenters, eq.gainsDb, safeMode, EqGainRange.DB_12)
        return profile.copy(
            graphicEq = eq.copy(bandMode = safeMode, gainRange = EqGainRange.DB_12, gainsDb = interpolated, activePresetName = null)
        )
    }

    fun switchGainRange(profile: DeviceProfile, range: EqGainRange): DeviceProfile {
        val safeRange = EqGainRange.DB_12
        val eq = profile.graphicEq
        val clamped = eq.gainsDb.map { it.coerceIn(-safeRange.maxDb, safeRange.maxDb) }
        return profile.copy(graphicEq = eq.copy(bandMode = EqBandMode.TEN, gainRange = safeRange, gainsDb = clamped))
    }

    fun updateBand(profile: DeviceProfile, index: Int, gainDb: Float): DeviceProfile {
        val normalized = switchBandMode(profile, EqBandMode.TEN)
        val eq = normalized.graphicEq
        if (index !in eq.gainsDb.indices) return normalized
        val next = eq.gainsDb.toMutableList()
        next[index] = gainDb.coerceIn(-EqGainRange.DB_12.maxDb, EqGainRange.DB_12.maxDb)
        return normalized.copy(graphicEq = eq.copy(enabled = true, gainRange = EqGainRange.DB_12, gainsDb = next, activePresetName = null))
    }

    fun updateBandRange(profile: DeviceProfile, fromIdx: Int, fromDb: Float, toIdx: Int, toDb: Float): DeviceProfile {
        val normalized = switchBandMode(profile, EqBandMode.TEN)
        val eq = normalized.graphicEq
        if (eq.gainsDb.isEmpty()) return normalized
        val lo = minOf(fromIdx, toIdx).coerceIn(0, eq.gainsDb.lastIndex)
        val hi = maxOf(fromIdx, toIdx).coerceIn(0, eq.gainsDb.lastIndex)
        val next = eq.gainsDb.toMutableList()
        for (i in lo..hi) {
            val t = if (hi == lo) 1f else (i - fromIdx).toFloat() / (toIdx - fromIdx).toFloat()
            val v = fromDb + (toDb - fromDb) * t
            next[i] = v.coerceIn(-EqGainRange.DB_12.maxDb, EqGainRange.DB_12.maxDb)
        }
        return normalized.copy(graphicEq = eq.copy(enabled = true, gainRange = EqGainRange.DB_12, gainsDb = next, activePresetName = null))
    }
}

data class PixelEqUiState(
    val settings: AppSettings = AppSettings(),
    val selectedDeviceKey: String = DeviceKey.SPEAKER,
    val isEditingActiveDevice: Boolean = true,
    val activeProfile: DeviceProfile = DeviceProfile.defaultFor(DeviceKey.SPEAKER, "Динамик Pixel 7 Pro"),
    val allProfiles: List<DeviceProfile> = emptyList(),
    val customPresets: List<CustomEqPreset> = emptyList(),
    val autoHeadroomDb: Float = 0f,
    val diagnostics: EngineDiagnosticSnapshot = EngineDiagnosticSnapshot(),
    val shizukuStatus: ShizukuStatus = ShizukuStatus(),
    val autoEqCatalog: List<AutoEqEntry> = emptyList(),
    val isCatalogSyncing: Boolean = false,
    val toastMessage: String? = null
)

class PixelEqViewModel(private val container: PixelEqContainer) : ViewModel() {
    private val manualSelectedDeviceKey = MutableStateFlow<String?>(null)
    private val toastMessage = MutableStateFlow<String?>(null)

    private val repoFlow = combine(
        container.profileRepository.state,
        container.audioEngine.diagnostics,
        manualSelectedDeviceKey
    ) { backup, diag, manualKey -> Triple(backup, diag, manualKey) }

    private val auxFlow = combine(
        container.shizukuController.status,
        container.autoEqCatalogRepository.entries,
        container.autoEqCatalogRepository.isSyncing,
        toastMessage
    ) { shiz, cat, syncing, msg -> AuxBundle(shiz, cat, syncing, msg) }

    val uiState: StateFlow<PixelEqUiState> = combine(repoFlow, auxFlow) { (backup, diag, manualKey), aux ->
        val activeKey = diag.activeMediaDevice.key
        val targetKey = manualKey ?: activeKey
        val rawProfile = backup.profiles[targetKey]
            ?: DeviceProfile.defaultFor(targetKey, diag.activeMediaDevice.displayName)
        val profile = dev.pixeleq.app.data.ProfileRepository.normalizeProfile(rawProfile)
        val preBands = if (profile.autoEq.enabled && !profile.autoEq.rawSpec.isNullOrBlank()) {
            AutoEqParserAndResampler.parseAndResample(profile.autoEq.rawSpec, diag.halCapabilities.maxPreEqBands, profile.autoEq.strength)
        } else emptyList()
        val centers = IsoFrequencyGrid.centerFrequenciesHz(profile.graphicEq.bandMode)
        val headroom = AutoEqParserAndResampler.computeChannelInputGains(profile, preBands, centers, profile.graphicEq.gainsDb).autoHeadroomDb
        PixelEqUiState(
            settings = backup.settings,
            selectedDeviceKey = targetKey,
            isEditingActiveDevice = targetKey == activeKey,
            activeProfile = profile,
            allProfiles = backup.profiles.values.sortedBy { it.displayName.lowercase() },
            customPresets = backup.customPresets,
            autoHeadroomDb = headroom,
            diagnostics = diag,
            shizukuStatus = aux.shizuku,
            autoEqCatalog = aux.catalog,
            isCatalogSyncing = aux.syncing,
            toastMessage = aux.toast
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), PixelEqUiState())

    private data class AuxBundle(
        val shizuku: ShizukuStatus,
        val catalog: List<AutoEqEntry>,
        val syncing: Boolean,
        val toast: String?
    )

    fun selectDeviceForEditing(deviceKey: String?) { manualSelectedDeviceKey.value = deviceKey }
    fun clearToast() { toastMessage.value = null }

    fun toggleMaster() = viewModelScope.launch {
        container.profileRepository.updateSettings { it.copy(masterEnabled = !it.masterEnabled) }
    }

    fun mutateProfile(debouncedPersist: Boolean = false, block: (DeviceProfile) -> DeviceProfile) = viewModelScope.launch {
        val cur = uiState.value
        container.profileRepository.mutateProfile(
            deviceKey = cur.selectedDeviceKey,
            fallbackDisplayName = cur.activeProfile.displayName,
            debouncedPersist = debouncedPersist,
            transform = block
        )
    }

    fun updateGraphicBand(index: Int, gainDb: Float) = mutateProfile(debouncedPersist = true) { p ->
        PixelEqProfileMutator.updateBand(p, index, gainDb)
    }

    fun updateGraphicBandStroke(fromIdx: Int, fromDb: Float, toIdx: Int, toDb: Float) =
        mutateProfile(debouncedPersist = true) { p ->
            PixelEqProfileMutator.updateBandRange(p, fromIdx, fromDb, toIdx, toDb)
        }

    fun updateAllGraphicBands(gainsDb: List<Float>, presetName: String? = null) = mutateProfile { p ->
        val normalized = PixelEqProfileMutator.switchBandMode(p, EqBandMode.TEN)
        val eq = normalized.graphicEq
        val clamped = gainsDb.take(EqBandMode.TEN.count).let { list ->
            if (list.size == EqBandMode.TEN.count) list else List(EqBandMode.TEN.count) { list.getOrElse(it) { 0f } }
        }.map { it.coerceIn(-EqGainRange.DB_12.maxDb, EqGainRange.DB_12.maxDb) }
        normalized.copy(graphicEq = eq.copy(enabled = true, bandMode = EqBandMode.TEN, gainRange = EqGainRange.DB_12, gainsDb = clamped, activePresetName = presetName))
    }

    fun switchBandMode(mode: EqBandMode) = mutateProfile { PixelEqProfileMutator.switchBandMode(it, EqBandMode.TEN) }
    fun switchGainRange(range: EqGainRange) = mutateProfile { PixelEqProfileMutator.switchGainRange(it, EqGainRange.DB_12) }
    fun flattenGraphicEq() = mutateProfile { p ->
        p.copy(graphicEq = p.graphicEq.copy(bandMode = EqBandMode.TEN, gainRange = EqGainRange.DB_12, gainsDb = List(EqBandMode.TEN.count) { 0f }, activePresetName = "Flat"))
    }

    fun saveCurrentAsPreset(name: String) = viewModelScope.launch {
        val clean = name.trim()
        if (clean.isEmpty()) return@launch
        val eq = uiState.value.activeProfile.graphicEq
        val preset = CustomEqPreset(UUID.randomUUID().toString(), clean, EqBandMode.TEN, EqGainRange.DB_12, eq.gainsDb)
        container.profileRepository.saveCustomPreset(preset)
        mutateProfile { it.copy(graphicEq = it.graphicEq.copy(activePresetName = clean)) }
        toastMessage.value = "Пресет «$clean» сохранён"
    }

    fun applyCustomPreset(preset: CustomEqPreset) = mutateProfile { p ->
        val adjustedGains = if (preset.bandMode == EqBandMode.TEN && preset.gainsDb.size == EqBandMode.TEN.count) {
            preset.gainsDb.map { it.coerceIn(-EqGainRange.DB_12.maxDb, EqGainRange.DB_12.maxDb) }
        } else {
            IsoFrequencyGrid.interpolateGains(
                IsoFrequencyGrid.centerFrequenciesHz(preset.bandMode),
                preset.gainsDb,
                EqBandMode.TEN,
                EqGainRange.DB_12
            )
        }
        p.copy(graphicEq = p.graphicEq.copy(enabled = true, bandMode = EqBandMode.TEN, gainRange = EqGainRange.DB_12, gainsDb = adjustedGains, activePresetName = preset.name))
    }

    fun selectAutoEqEntry(entry: AutoEqEntry) = viewModelScope.launch {
        container.autoEqCatalogRepository.resolveRawSpec(entry)
            .onSuccess { raw ->
                mutateProfile { p ->
                    p.copy(autoEq = p.autoEq.copy(enabled = true, presetId = entry.id, presetName = entry.name, rawSpec = raw))
                }
                toastMessage.value = "AutoEq: ${entry.name}"
            }
            .onFailure { toastMessage.value = "Ошибка загрузки AutoEq: ${it.message}" }
    }

    fun syncAutoEqCatalog() = viewModelScope.launch {
        container.autoEqCatalogRepository.syncOnlineCatalog()
            .onSuccess { count -> toastMessage.value = "Загружено $count профилей AutoEq" }
            .onFailure { toastMessage.value = "Не удалось обновить AutoEq: ${it.message}" }
    }

    fun importAutoEqText(name: String, rawText: String) = viewModelScope.launch {
        container.autoEqCatalogRepository.importFromText(name, rawText)
            .onSuccess { selectAutoEqEntry(it) }
            .onFailure { toastMessage.value = it.message ?: "Ошибка импорта .txt" }
    }

    fun updateBassTuner(mode: BassTunerMode? = null, cutoffHz: Float? = null, boostDb: Float? = null, enabled: Boolean? = null) =
        mutateProfile { p ->
            val b = p.bassTuner
            p.copy(bassTuner = b.copy(
                enabled = enabled ?: b.enabled,
                mode = mode ?: b.mode,
                cutoffHz = (cutoffHz ?: b.cutoffHz).coerceIn(50f, 250f),
                boostDb = (boostDb ?: b.boostDb).coerceIn(0f, 12f)
            ))
        }

    fun updateLimiter(enabled: Boolean? = null, thresholdDb: Float? = null, releaseMs: Float? = null) =
        mutateProfile(debouncedPersist = true) { p ->
            val l = p.limiter
            p.copy(limiter = l.copy(
                enabled = enabled ?: l.enabled,
                thresholdDb = (thresholdDb ?: l.thresholdDb).coerceIn(-6f, -0.1f),
                ratio = l.ratio.coerceAtLeast(4f),
                attackMs = 2f,
                releaseMs = (releaseMs ?: l.releaseMs).coerceIn(20f, 300f),
                postGainDb = 0f
            ))
        }

    fun updateAttenuator(autoHeadroomEnabled: Boolean? = null, manualAttenuationDb: Float? = null) =
        mutateProfile(debouncedPersist = true) { p ->
            p.copy(
                autoHeadroomEnabled = autoHeadroomEnabled ?: p.autoHeadroomEnabled,
                manualPreGainDb = (manualAttenuationDb ?: p.manualPreGainDb).coerceIn(-18f, 0f)
            )
        }

    fun updateSettings(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        container.profileRepository.updateSettings(transform)
    }

    fun requestShizukuPermission() { container.shizukuController.requestShizukuPermission() }

    fun grantDumpViaShizuku() = viewModelScope.launch {
        container.shizukuController.grantDumpPermissionViaShizuku()
            .onSuccess {
                toastMessage.value = "Право DUMP выдано (переживает перезагрузки)"
                DspForegroundService.start(container.appContext, DspForegroundService.ACTION_SYNC_NOW)
            }
            .onFailure { toastMessage.value = "Не удалось выдать DUMP: ${it.message}" }
    }

    fun syncAudioFlingerNow() { DspForegroundService.start(container.appContext, DspForegroundService.ACTION_SYNC_NOW) }
    fun reprobeHalCapabilities() { DspForegroundService.start(container.appContext, DspForegroundService.ACTION_REPROBE_HAL) }
    fun exportBackupJson(): String = container.profileRepository.exportBackupJson()

    fun importBackupJson(raw: String) = viewModelScope.launch {
        container.profileRepository.importBackupJson(raw)
            .onSuccess { toastMessage.value = "Профили и пресеты восстановлены" }
            .onFailure { toastMessage.value = "Ошибка JSON-бэкапа: ${it.message}" }
    }

    class Factory(private val container: PixelEqContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PixelEqViewModel(container) as T
    }
}
