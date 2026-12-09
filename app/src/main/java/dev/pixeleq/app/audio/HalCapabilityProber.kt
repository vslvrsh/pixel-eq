package dev.pixeleq.app.audio

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.PresetReverb
import android.os.Build
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.pow

class HalCapabilityProber(
    private val context: Context,
    private val dataStore: DataStore<Preferences>
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun getOrProbe(forceRefresh: Boolean = false): HalCapabilities = withContext(Dispatchers.IO) {
        val fp = Build.FINGERPRINT
        if (!forceRefresh) {
            val cached = runCatching {
                dataStore.data.first()[KEY_HAL_CAPS]?.let { json.decodeFromString<HalCapabilities>(it) }
            }.getOrNull()
            if (cached != null && cached.buildFingerprint == fp) return@withContext cached
        }
        val am = context.getSystemService(AudioManager::class.java)
        val probeSession = am.generateAudioSessionId()
        val maxPre = probeBandLimit(probeSession, isPre = true)
        val maxPost = probeBandLimit(probeSession, isPre = false)
        val reverbOk = probeReverb(probeSession)
        val result = HalCapabilities(fp, maxPre, maxPost, reverbOk, System.currentTimeMillis())
        Log.d(TAG, "HAL probe verified: pre=$maxPre post=$maxPost reverb=$reverbOk fp=$fp")
        runCatching { dataStore.edit { it[KEY_HAL_CAPS] = json.encodeToString(result) } }
        result
    }

    private fun probeBandLimit(sessionId: Int, isPre: Boolean): Int {
        for (candidate in intArrayOf(31, 24, 16, 10)) {
            if (verifyBandCount(sessionId, candidate, isPre)) return candidate
        }
        return 10
    }

    private fun verifyBandCount(sessionId: Int, bands: Int, isPre: Boolean): Boolean {
        var dp: DynamicsProcessing? = null
        return try {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, isPre, if (isPre) bands else 0, false, 0,
                !isPre, if (!isPre) bands else 0, false,
            ).build()
            dp = DynamicsProcessing(0, sessionId, cfg)
            val sentinelGain = 3.5f
            val lastIdx = bands - 1
            for (i in 0 until bands) {
                val cutoff = (20.0 * 1000.0.pow((i + 1).toDouble() / bands)).toFloat().coerceAtMost(20000f)
                val band = DynamicsProcessing.EqBand(true, cutoff, if (i == lastIdx) sentinelGain else 0f)
                if (isPre) dp.setPreEqBandAllChannelsTo(i, band) else dp.setPostEqBandAllChannelsTo(i, band)
            }
            val readback = if (isPre) dp.getPreEqBandByChannelIndex(0, lastIdx) else dp.getPostEqBandByChannelIndex(0, lastIdx)
            abs(readback.gain - sentinelGain) < 0.5f
        } catch (t: Throwable) {
            Log.w(TAG, "Probe failed for bands=$bands isPre=$isPre: ${t.message}")
            false
        } finally {
            runCatching { dp?.release() }
        }
    }

    private fun probeReverb(sessionId: Int): Boolean {
        var rev: PresetReverb? = null
        return try {
            rev = PresetReverb(0, sessionId)
            rev.preset = PresetReverb.PRESET_SMALLROOM
            true
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { rev?.release() }
        }
    }

    companion object {
        private const val TAG = "PixelEQ"
        private val KEY_HAL_CAPS = stringPreferencesKey("hal_capabilities_json")
    }
}
