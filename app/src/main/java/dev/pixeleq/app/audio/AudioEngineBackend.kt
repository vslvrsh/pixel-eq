package dev.pixeleq.app.audio

import dev.pixeleq.app.domain.dsp.AutoEqParserAndResampler
import dev.pixeleq.app.domain.dsp.BandSpec
import dev.pixeleq.app.domain.dsp.IsoFrequencyGrid
import dev.pixeleq.app.domain.model.AppSettings
import dev.pixeleq.app.domain.model.BassTunerMode
import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.DeviceProfile
import dev.pixeleq.app.domain.model.DumpChannel
import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import dev.pixeleq.app.domain.model.LimiterConfig
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
data class HalCapabilities(
    val buildFingerprint: String = "",
    val maxPreEqBands: Int = 31,
    val maxPostEqBands: Int = 31,
    val reverbSupported: Boolean = true,
    val verifiedAtMs: Long = 0L
)

data class EngineDiagnosticSnapshot(
    val masterEnabled: Boolean = true,
    val activeMediaDevice: OutputDeviceDescriptor = OutputDeviceDescriptor(
        DeviceKey.SPEAKER, "Динамик Pixel 7 Pro", OutputDeviceCategory.SPEAKER
    ),
    val connectedDevices: List<OutputDeviceDescriptor> = listOf(activeMediaDevice),
    val halCapabilities: HalCapabilities = HalCapabilities(),
    val dumpChannel: DumpChannel = DumpChannel.STANDARD_FALLBACK,
    val session0ActiveOnThread: String? = null,
    val sessions: List<SessionDecision> = emptyList(),
    val controlLostSessions: Set<Int> = emptySet(),
    val lastSyncMs: Long = 0L,
    val offloadWarningPackages: Set<String> = emptySet(),
    val lastError: String? = null
)

data class MbcBandPlan(
    val enabled: Boolean,
    val cutoffHz: Float,
    val attackMs: Float,
    val releaseMs: Float,
    val ratio: Float,
    val thresholdDb: Float,
    val kneeWidthDb: Float,
    val noiseGateDb: Float,
    val expanderRatio: Float,
    val preGainDb: Float,
    val postGainDb: Float
)

data class MappedDspStages(
    val leftInputGainDb: Float,
    val rightInputGainDb: Float,
    val autoHeadroomDb: Float,
    val preEqEnabled: Boolean,
    val preEqBands: List<BandSpec>,
    val mbcEnabled: Boolean,
    val mbcBands: List<MbcBandPlan>,
    val postEqEnabled: Boolean,
    val postEqBands: List<BandSpec>,
    val limiterEnabled: Boolean,
    val limiter: LimiterConfig
)

interface AudioEngineBackend {
    val diagnostics: StateFlow<EngineDiagnosticSnapshot>
    fun updateHalCapabilities(capabilities: HalCapabilities)
    fun updateProfiles(profiles: Map<String, DeviceProfile>, settings: AppSettings)
    fun updateDevices(activeMedia: OutputDeviceDescriptor, connected: List<OutputDeviceDescriptor>)
    fun onAudioBecomingNoisy()
    fun updateDumpChannel(channel: DumpChannel)
    fun applySyncPlan(plan: SyncPlan, activeMediaDevice: OutputDeviceDescriptor)
    fun attachFallbackBroadcastSession(sessionId: Int, packageName: String, activeMediaDevice: OutputDeviceDescriptor)
    fun detachFallbackBroadcastSession(sessionId: Int)
    fun currentlyAttachedSessions(): Set<Int>
    fun setMasterEnabled(enabled: Boolean)
    fun releaseAll()
}

object DynamicsProcessingConfigMapper {
    private const val MAX_MANUAL_EQ_BANDS = 10
    private const val MAX_MANUAL_EQ_DB = 12f
    private const val SAFE_NOISE_GATE_DB = -100f

    fun buildStagePlan(
        profile: DeviceProfile,
        maxPreEqBands: Int,
        maxPostEqBands: Int,
        bypassDualRoute: Boolean,
        offloadFallback10Band: Boolean
    ): MappedDspStages {
        val safeLimiter = sanitizeLimiter(profile.limiter)
        if (bypassDualRoute) {
            return MappedDspStages(
                leftInputGainDb = 0f,
                rightInputGainDb = 0f,
                autoHeadroomDb = 0f,
                preEqEnabled = false,
                preEqBands = emptyList(),
                mbcEnabled = false,
                mbcBands = emptyList(),
                postEqEnabled = false,
                postEqBands = emptyList(),
                limiterEnabled = true,
                limiter = safeLimiter
            )
        }

        val effectivePreCap = if (offloadFallback10Band) minOf(maxPreEqBands, 10) else maxPreEqBands.coerceIn(1, 31)
        val effectivePostCap = minOf(maxPostEqBands.coerceAtLeast(1), MAX_MANUAL_EQ_BANDS)

        val preBands = if (profile.autoEq.enabled && !profile.autoEq.rawSpec.isNullOrBlank()) {
            AutoEqParserAndResampler.parseAndResample(
                rawSpec = profile.autoEq.rawSpec,
                maxBands = effectivePreCap,
                strength = profile.autoEq.strength
            )
        } else emptyList()

        val postBands = if (profile.graphicEq.enabled) {
            buildManualPostEqBands(profile, effectivePostCap)
        } else emptyList()

        val postCenters = FloatArray(postBands.size) { postBands[it].centerHz }
        val postGains = postBands.map { it.gainDb }
        val inputGains = AutoEqParserAndResampler.computeChannelInputGains(profile, preBands, postCenters, postGains)
        val mbcBands = if (profile.bassTuner.enabled) buildBassTunerMbc(profile) else emptyList()

        return MappedDspStages(
            leftInputGainDb = inputGains.leftDb,
            rightInputGainDb = inputGains.rightDb,
            autoHeadroomDb = inputGains.autoHeadroomDb,
            preEqEnabled = profile.autoEq.enabled && preBands.isNotEmpty(),
            preEqBands = preBands,
            mbcEnabled = profile.bassTuner.enabled && mbcBands.isNotEmpty(),
            mbcBands = mbcBands,
            postEqEnabled = profile.graphicEq.enabled && postBands.isNotEmpty(),
            postEqBands = postBands,
            limiterEnabled = profile.limiter.enabled,
            limiter = safeLimiter
        )
    }

    private fun buildManualPostEqBands(profile: DeviceProfile, cap: Int): List<BandSpec> {
        val eq = profile.graphicEq
        val srcCenters = IsoFrequencyGrid.centerFrequenciesHz(eq.bandMode)
        val tenGains = if (eq.bandMode == EqBandMode.TEN && eq.gainsDb.size == EqBandMode.TEN.count) {
            eq.gainsDb.map { if (it.isFinite()) it.coerceIn(-MAX_MANUAL_EQ_DB, MAX_MANUAL_EQ_DB) else 0f }
        } else {
            IsoFrequencyGrid.interpolateGains(srcCenters, eq.gainsDb, EqBandMode.TEN, EqGainRange.DB_12)
        }
        val tenCenters = IsoFrequencyGrid.centerFrequenciesHz(EqBandMode.TEN)
        val targetCount = minOf(tenCenters.size, cap).coerceAtLeast(1)
        return if (targetCount == tenCenters.size) {
            val cutoffs = IsoFrequencyGrid.upperCutoffFrequenciesHz(tenCenters, nyquistCapHz = 20000f)
            tenCenters.indices.map { i -> BandSpec(tenCenters[i], cutoffs[i], tenGains[i].coerceIn(-MAX_MANUAL_EQ_DB, MAX_MANUAL_EQ_DB)) }
        } else {
            val rawGraphic = "GraphicEQ: " + tenCenters.indices.joinToString("; ") { i -> "${tenCenters[i]} ${tenGains[i]}" }
            AutoEqParserAndResampler.parseAndResample(rawGraphic, maxBands = targetCount, strength = 1f)
                .map { it.copy(gainDb = it.gainDb.coerceIn(-MAX_MANUAL_EQ_DB, MAX_MANUAL_EQ_DB)) }
        }
    }

    private fun sanitizeLimiter(limiter: LimiterConfig): LimiterConfig = LimiterConfig(
        enabled = limiter.enabled,
        thresholdDb = if (limiter.thresholdDb.isFinite()) limiter.thresholdDb.coerceIn(-6f, -0.1f) else -0.8f,
        ratio = if (limiter.ratio.isFinite()) limiter.ratio.coerceAtLeast(4f) else 10f,
        attackMs = 2f,
        releaseMs = if (limiter.releaseMs.isFinite()) limiter.releaseMs.coerceIn(20f, 300f) else 80f,
        postGainDb = 0f
    )

    private fun buildBassTunerMbc(profile: DeviceProfile): List<MbcBandPlan> {
        val cfg = profile.bassTuner
        val cutoff = if (cfg.cutoffHz.isFinite()) cfg.cutoffHz.coerceIn(50f, 250f) else 100f
        val boost = if (cfg.boostDb.isFinite()) cfg.boostDb.coerceIn(0f, 12f) else 0f
        val lowBand = when (cfg.mode) {
            BassTunerMode.NATURAL -> MbcBandPlan(true, cutoff, 15f, 120f, 1.3f, -16f, 6f, SAFE_NOISE_GATE_DB, 1f, 0f, boost)
            BassTunerMode.PUNCHY -> MbcBandPlan(true, cutoff, 28f, 75f, 2.0f, -18f, 4f, SAFE_NOISE_GATE_DB, 1f, 0f, boost)
            BassTunerMode.SUSTAIN -> MbcBandPlan(true, cutoff, 6f, 200f, 2.8f, -22f, 8f, SAFE_NOISE_GATE_DB, 1f, 0f, boost)
        }
        val highBand = MbcBandPlan(false, 20000f, 10f, 100f, 1f, 0f, 0f, SAFE_NOISE_GATE_DB, 1f, 0f, 0f)
        return listOf(lowBand, highBand)
    }
}
