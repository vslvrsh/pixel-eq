package dev.pixeleq.app.domain.dsp

import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.DeviceProfile
import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

class AutoEqParserAndResamplerTest {
    @Test
    fun parses127BandGraphicEq_resamplesTo31StrictMonotonicBands_scalesByStrength() {
        val raw = "GraphicEQ: " + (0 until 127).joinToString("; ") { i ->
            val f = 20.0 * 1000.0.pow(i / 126.0)
            "%.1f %.2f".format(Locale.US, f, if (f < 100.0) 6.0 else -2.0)
        }
        val bands = AutoEqParserAndResampler.parseAndResample(raw, maxBands = 31, strength = 0.5f)
        assertEquals(31, bands.size)
        assertTrue(bands.zipWithNext().all { (a, b) -> b.cutoffHz > a.cutoffHz })
        assertEquals(3.0f, bands.first().gainDb, 0.35f)
        assertEquals(-1.0f, bands.last().gainDb, 0.35f)
    }

    @Test
    fun parsesParametricEq_withRbjFilters_ignoresOffAndMalformedLines() {
        val raw = "Preamp: -6.2 dB\r\n" +
            "Filter 1: ON PK Fc 100 Hz Gain 6.0 dB Q 1.41\r\n" +
            "Filter 2: OFF PK Fc 1000 Hz Gain 12.0 dB Q 1.0\r\n" +
            "Filter 3: ON LSC Fc 105 Hz Gain 3.0 dB Q 0.71\r\n" +
            "Filter 4: ON HSC Fc 10000 Hz Gain -2.0 dB Q 0.71\r\n" +
            "Filter 5: ON UNKNOWN Fc 500 Hz Gain 9.0 dB Q 1.0\r\n" +
            "GARBAGE LINE\r\n"
        val bands = AutoEqParserAndResampler.parseAndResample(raw, maxBands = 31)
        assertEquals(31, bands.size)
        assertTrue(bands.all { it.gainDb.isFinite() })
        val band100 = bands.minBy { abs(it.centerHz - 100f) }
        val band1k = bands.minBy { abs(it.centerHz - 1000f) }
        assertTrue("Expected >6.5 dB near 100Hz, got ${band100.gainDb}", band100.gainDb > 6.5f)
        assertTrue("Expected <1.0 dB near 1kHz, got ${band1k.gainDb}", abs(band1k.gainDb) < 1.0f)
    }

    @Test
    fun parsesCommaDecimalsAndOutOfBandPointsSafely() {
        val raw = "GraphicEQ: 5 4,0; 20 3,5; 1000 -2,5; 40000 -4,0"
        val bands = AutoEqParserAndResampler.parseAndResample(raw, maxBands = 16)
        assertEquals(16, bands.size)
        assertTrue(bands.all { it.gainDb.isFinite() })
        assertTrue(bands.zipWithNext().all { (a, b) -> b.cutoffHz > a.cutoffHz })
    }

    @Test
    fun computeChannelInputGains_sumsWorstCaseActivePeaksAcrossStages_andBalanceOnlyAttenuates() {
        val base = DeviceProfile.defaultFor(DeviceKey.SPEAKER, "Speaker")
        val profile = base.copy(
            autoEq = base.autoEq.copy(enabled = true),
            graphicEq = base.graphicEq.copy(
                enabled = true,
                bandMode = EqBandMode.TEN,
                gainRange = EqGainRange.DB_12,
                gainsDb = listOf(6f, 2f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            ),
            bassTuner = base.bassTuner.copy(enabled = true, boostDb = 4f),
            channelBalanceDb = 3f
        )
        val preBands = listOf(BandSpec(1000f, 2000f, 2.5f), BandSpec(8000f, 20000f, -3f))
        val res = AutoEqParserAndResampler.computeChannelInputGains(
            profile,
            preBands,
            IsoFrequencyGrid.centerFrequenciesHz(EqBandMode.TEN),
            profile.graphicEq.gainsDb
        )
        assertEquals(-12.5f, res.autoHeadroomDb, 0.01f)
        assertEquals(-12.5f, res.rightDb, 0.01f)
        assertEquals(-15.5f, res.leftDb, 0.01f)
    }
}
