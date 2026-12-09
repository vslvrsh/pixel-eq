package dev.pixeleq.app.domain.model

import kotlinx.serialization.Serializable

object DeviceKey {
    const val SPEAKER = "speaker"
    const val WIRED = "wired"

    fun usb(productName: String): String =
        "usb:${productName.trim().lowercase().ifEmpty { "dac" }}"

    fun bt(identifier: String): String =
        "bt:${identifier.trim().lowercase().ifEmpty { "audio" }}"
}

@Serializable
enum class EqBandMode(val count: Int) {
    TEN(10),
    FIFTEEN(15),
    THIRTY_ONE(31)
}

@Serializable
enum class EqGainRange(val maxDb: Float) {
    DB_12(12f),
    DB_18(18f),
    DB_24(24f)
}

@Serializable
enum class BassTunerMode { NATURAL, PUNCHY, SUSTAIN }

@Serializable
enum class ReverbPresetOption {
    SMALL_ROOM, MEDIUM_ROOM, LARGE_ROOM, MEDIUM_HALL, LARGE_HALL, PLATE
}

@Serializable
data class AutoEqConfig(
    val enabled: Boolean = false,
    val presetId: String? = null,
    val presetName: String? = null,
    val strength: Float = 1f,
    val rawSpec: String? = null
)

@Serializable
data class GraphicEqConfig(
    val enabled: Boolean = false,
    val bandMode: EqBandMode = EqBandMode.TEN,
    val gainRange: EqGainRange = EqGainRange.DB_12,
    val gainsDb: List<Float> = List(EqBandMode.TEN.count) { 0f },
    val activePresetName: String? = null
)

@Serializable
data class BassTunerConfig(
    val enabled: Boolean = false,
    val mode: BassTunerMode = BassTunerMode.NATURAL,
    val cutoffHz: Float = 100f,
    val boostDb: Float = 4f
)

@Serializable
data class LimiterConfig(
    val enabled: Boolean = true,
    val thresholdDb: Float = -0.8f,
    val ratio: Float = 10f,
    val attackMs: Float = 2f,
    val releaseMs: Float = 80f,
    val postGainDb: Float = 0f
)

@Serializable
data class DeviceProfile(
    val deviceKey: String,
    val displayName: String,
    val autoEq: AutoEqConfig = AutoEqConfig(),
    val graphicEq: GraphicEqConfig = GraphicEqConfig(),
    val bassTuner: BassTunerConfig = BassTunerConfig(),
    val limiter: LimiterConfig = LimiterConfig(),
    val channelBalanceDb: Float = 0f,
    val reverbEnabled: Boolean = false,
    val reverbPreset: ReverbPresetOption = ReverbPresetOption.SMALL_ROOM,
    val autoHeadroomEnabled: Boolean = true,
    val manualPreGainDb: Float = 0f,
    val globalMixEnabled: Boolean = false
) {
    companion object {
        fun defaultFor(key: String, displayName: String): DeviceProfile =
            DeviceProfile(deviceKey = key, displayName = displayName)
    }
}

@Serializable
enum class AppLanguage { SYSTEM, RU, EN }

@Serializable
data class AppSettings(
    val masterEnabled: Boolean = true,
    val legacyGlobalMixEnabled: Boolean = false,
    val skipFastTracks: Boolean = false,
    val offloadFallbackEnabled: Boolean = false,
    val excludedPackages: Set<String> = emptySet(),
    val language: AppLanguage = AppLanguage.SYSTEM
)

@Serializable
enum class DumpChannel {
    DUMP_MEMFD,
    SHIZUKU_USER_SERVICE,
    STANDARD_FALLBACK
}

@Serializable
enum class SessionStatus {
    ATTACHED_VERIFIED,
    ATTACHED_UNVERIFIED,
    COVERED_BY_SESSION_0,
    EXCLUDED_CALL_VOIP,
    EXCLUDED_BLACKLIST,
    UNSUPPORTED_RAW_MMAP,
    OFFLOAD_LIMITED_BYPASSED,
    OFFLOAD_FALLBACK_ACTIVE
}
