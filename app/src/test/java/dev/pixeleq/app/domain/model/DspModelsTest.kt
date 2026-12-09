package dev.pixeleq.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DspModelsTest {
    @Test
    fun defaultDeviceProfile_uses10Bands_12DbRange_safeLimiter_andLegacyGlobalMixOff() {
        val p = DeviceProfile.defaultFor(DeviceKey.SPEAKER, "Pixel Speaker")
        assertEquals(EqBandMode.TEN, p.graphicEq.bandMode)
        assertEquals(10, p.graphicEq.gainsDb.size)
        assertEquals(EqGainRange.DB_12, p.graphicEq.gainRange)
        assertTrue(p.autoHeadroomEnabled)
        assertTrue(p.limiter.enabled)
        assertTrue(p.limiter.thresholdDb in -1.0f..-0.5f)
        assertTrue(p.limiter.ratio >= 4.0f)
        assertEquals(0f, p.limiter.postGainDb, 0.001f)
        assertFalse(p.globalMixEnabled)
        assertFalse(AppSettings().legacyGlobalMixEnabled)
    }
}
