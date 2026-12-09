package dev.pixeleq.app.data

import dev.pixeleq.app.domain.model.AppSettings
import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.DeviceProfile
import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import dev.pixeleq.app.domain.model.GraphicEqConfig
import dev.pixeleq.app.domain.model.LimiterConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileRepositorySerializationTest {
    @Test
    fun backupJsonRoundTrip_migratesLegacy31BandAndSquashedLimiterSafely() {
        val legacyProfile = DeviceProfile.defaultFor(DeviceKey.SPEAKER, "Pixel Speaker").copy(
            graphicEq = GraphicEqConfig(true, EqBandMode.THIRTY_ONE, EqGainRange.DB_18, List(31) { 15f }, "Old"),
            limiter = LimiterConfig(enabled = true, thresholdDb = -12.0f, ratio = 2f, releaseMs = 80f, postGainDb = 5f),
            globalMixEnabled = true
        )
        val backup = PixelEqBackup(
            settings = AppSettings(
                masterEnabled = true,
                legacyGlobalMixEnabled = false,
                skipFastTracks = true,
                offloadFallbackEnabled = true,
                excludedPackages = setOf("com.example.game")
            ),
            profiles = mapOf(DeviceKey.SPEAKER to legacyProfile),
            customPresets = listOf(
                CustomEqPreset(
                    id = "p1",
                    name = "Warm V",
                    bandMode = EqBandMode.THIRTY_ONE,
                    gainRange = EqGainRange.DB_18,
                    gainsDb = List(31) { 1.5f }
                )
            )
        )
        val encoded = ProfileRepository.encodeBackupJson(backup)
        val decoded = ProfileRepository.decodeBackupJson(encoded).getOrThrow()
        val p = decoded.profiles.getValue(DeviceKey.SPEAKER)
        assertEquals(EqBandMode.TEN, p.graphicEq.bandMode)
        assertEquals(10, p.graphicEq.gainsDb.size)
        assertEquals(EqGainRange.DB_12, p.graphicEq.gainRange)
        assertTrue(p.graphicEq.gainsDb.all { it in -12f..12f })
        assertTrue(p.limiter.thresholdDb in -1.0f..-0.5f)
        assertTrue(p.limiter.ratio >= 4f)
        assertEquals(0f, p.limiter.postGainDb, 0.001f)
        assertFalse(p.globalMixEnabled)
        assertEquals(EqBandMode.TEN, decoded.customPresets.first().bandMode)
        assertEquals(10, decoded.customPresets.first().gainsDb.size)
    }
}
