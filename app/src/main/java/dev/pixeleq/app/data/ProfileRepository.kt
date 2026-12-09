package dev.pixeleq.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.pixeleq.app.domain.dsp.IsoFrequencyGrid
import dev.pixeleq.app.domain.model.AppSettings
import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.DeviceProfile
import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import dev.pixeleq.app.domain.model.LimiterConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class CustomEqPreset(
    val id: String,
    val name: String,
    val bandMode: EqBandMode,
    val gainRange: EqGainRange,
    val gainsDb: List<Float>
)

@Serializable
data class PixelEqBackup(
    val version: Int = 1,
    val settings: AppSettings = AppSettings(),
    val profiles: Map<String, DeviceProfile> = mapOf(
        DeviceKey.SPEAKER to DeviceProfile.defaultFor(DeviceKey.SPEAKER, "Динамик Pixel 7 Pro")
    ),
    val customPresets: List<CustomEqPreset> = emptyList()
)

class ProfileRepository(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope
) {
    private val mutex = Mutex()
    private val initLoaded = CompletableDeferred<Unit>()
    private var persistJob: Job? = null
    private val _state = MutableStateFlow(PixelEqBackup())
    val state: StateFlow<PixelEqBackup> = _state.asStateFlow()

    init {
        scope.launch {
            try {
                val raw = dataStore.data.first()[KEY_STATE]
                if (!raw.isNullOrBlank()) {
                    decodeBackupJson(raw).onSuccess { _state.value = it }
                }
            } finally {
                initLoaded.complete(Unit)
            }
        }
    }

    suspend fun updateProfile(profile: DeviceProfile) {
        mutate { current -> current.copy(profiles = current.profiles + (profile.deviceKey to profile)) }
    }

    suspend fun mutateProfile(
        deviceKey: String,
        fallbackDisplayName: String,
        debouncedPersist: Boolean = false,
        transform: (DeviceProfile) -> DeviceProfile
    ) {
        mutate(debouncedPersist = debouncedPersist) { current ->
            val base = current.profiles[deviceKey] ?: DeviceProfile.defaultFor(deviceKey, fallbackDisplayName)
            val next = transform(base)
            current.copy(profiles = current.profiles + (next.deviceKey to next))
        }
    }

    suspend fun ensureProfile(deviceKey: String, displayName: String): DeviceProfile {
        initLoaded.await()
        return mutex.withLock {
            val existing = _state.value.profiles[deviceKey]
            if (existing != null) return@withLock existing
            val created = DeviceProfile.defaultFor(deviceKey, displayName)
            val updated = _state.value.copy(profiles = _state.value.profiles + (deviceKey to created))
            _state.value = updated
            persistNow(updated)
            created
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        mutate { current -> current.copy(settings = transform(current.settings)) }
    }

    suspend fun saveCustomPreset(preset: CustomEqPreset) {
        mutate { current ->
            val filtered = current.customPresets.filterNot { it.id == preset.id }
            current.copy(customPresets = filtered + preset)
        }
    }

    suspend fun deleteCustomPreset(id: String) {
        mutate { current -> current.copy(customPresets = current.customPresets.filterNot { it.id == id }) }
    }

    fun exportBackupJson(): String = encodeBackupJson(_state.value)

    suspend fun importBackupJson(jsonStr: String): Result<Unit> {
        initLoaded.await()
        return decodeBackupJson(jsonStr).mapCatching { decoded ->
            mutex.withLock {
                persistJob?.cancel()
                _state.value = decoded
                persistNow(decoded)
            }
        }
    }

    private suspend fun mutate(debouncedPersist: Boolean = false, block: (PixelEqBackup) -> PixelEqBackup) {
        initLoaded.await()
        mutex.withLock {
            val updated = block(_state.value)
            _state.value = updated
            if (debouncedPersist) {
                persistJob?.cancel()
                persistJob = scope.launch {
                    delay(250L)
                    mutex.withLock { persistNow(_state.value) }
                }
            } else {
                persistJob?.cancel()
                persistNow(updated)
            }
        }
    }

    private suspend fun persistNow(backup: PixelEqBackup) {
        val encoded = encodeBackupJson(backup)
        dataStore.edit { prefs -> prefs[KEY_STATE] = encoded }
    }

    companion object {
        private val KEY_STATE = stringPreferencesKey("pixeleq_state_json")
        private val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }

        fun encodeBackupJson(backup: PixelEqBackup): String = json.encodeToString(backup)

        fun decodeBackupJson(raw: String): Result<PixelEqBackup> =
            runCatching { normalizeBackup(json.decodeFromString<PixelEqBackup>(raw)) }

        fun normalizeProfile(profile: DeviceProfile): DeviceProfile {
            val eq = profile.graphicEq
            val tenGains = if (eq.bandMode == EqBandMode.TEN && eq.gainsDb.size == EqBandMode.TEN.count) {
                eq.gainsDb.map { if (it.isFinite()) it.coerceIn(-12f, 12f) else 0f }
            } else {
                val srcCenters = IsoFrequencyGrid.centerFrequenciesHz(eq.bandMode)
                IsoFrequencyGrid.interpolateGains(srcCenters, eq.gainsDb, EqBandMode.TEN, EqGainRange.DB_12)
            }
            val lim = profile.limiter
            val safeThreshold = if (!lim.thresholdDb.isFinite() || lim.thresholdDb <= -11.5f) {
                LimiterConfig().thresholdDb
            } else lim.thresholdDb.coerceIn(-6f, -0.1f)
            val safeLimiter = lim.copy(
                thresholdDb = safeThreshold,
                ratio = if (lim.ratio.isFinite()) lim.ratio.coerceAtLeast(4f) else 10f,
                attackMs = 2f,
                releaseMs = if (lim.releaseMs.isFinite()) lim.releaseMs.coerceIn(20f, 300f) else 80f,
                postGainDb = 0f
            )
            val safeBass = profile.bassTuner.copy(
                cutoffHz = if (profile.bassTuner.cutoffHz.isFinite()) profile.bassTuner.cutoffHz.coerceIn(50f, 250f) else 100f,
                boostDb = if (profile.bassTuner.boostDb.isFinite()) profile.bassTuner.boostDb.coerceIn(0f, 12f) else 0f
            )
            return profile.copy(
                graphicEq = eq.copy(bandMode = EqBandMode.TEN, gainRange = EqGainRange.DB_12, gainsDb = tenGains),
                bassTuner = safeBass,
                limiter = safeLimiter,
                manualPreGainDb = if (profile.manualPreGainDb.isFinite()) profile.manualPreGainDb.coerceIn(-18f, 0f) else 0f,
                channelBalanceDb = if (profile.channelBalanceDb.isFinite()) profile.channelBalanceDb.coerceIn(-12f, 12f) else 0f,
                reverbEnabled = false,
                globalMixEnabled = false
            )
        }

        private fun normalizeBackup(backup: PixelEqBackup): PixelEqBackup {
            val normalizedProfiles = backup.profiles.mapValues { (_, p) -> normalizeProfile(p) }
            val normalizedPresets = backup.customPresets.map { preset ->
                val ten = if (preset.bandMode == EqBandMode.TEN && preset.gainsDb.size == EqBandMode.TEN.count) {
                    preset.gainsDb.map { if (it.isFinite()) it.coerceIn(-12f, 12f) else 0f }
                } else {
                    IsoFrequencyGrid.interpolateGains(
                        IsoFrequencyGrid.centerFrequenciesHz(preset.bandMode),
                        preset.gainsDb, EqBandMode.TEN, EqGainRange.DB_12
                    )
                }
                preset.copy(bandMode = EqBandMode.TEN, gainRange = EqGainRange.DB_12, gainsDb = ten)
            }
            return backup.copy(profiles = normalizedProfiles, customPresets = normalizedPresets)
        }
    }
}
