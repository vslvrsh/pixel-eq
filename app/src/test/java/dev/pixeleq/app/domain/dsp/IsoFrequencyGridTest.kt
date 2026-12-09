package dev.pixeleq.app.domain.dsp

import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class IsoFrequencyGridTest {
    @Test
    fun thirtyOneBandGrid_spans20HzTo20kHz_withStrictlyIncreasingGeometricCutoffs() {
        val centers = IsoFrequencyGrid.centerFrequenciesHz(EqBandMode.THIRTY_ONE)
        assertEquals(31, centers.size)
        assertEquals(20f, centers.first(), 0.01f)
        assertEquals(20000f, centers.last(), 0.01f)
        val cutoffs = IsoFrequencyGrid.upperCutoffFrequenciesHz(centers)
        assertEquals(31, cutoffs.size)
        assertEquals(sqrt(20f * 25f), cutoffs[0], 0.05f)
        assertTrue(cutoffs.toList().zipWithNext().all { (a, b) -> b > a })
        assertEquals(20000f, cutoffs.last(), 0.01f)
    }

    @Test
    fun tenAndFifteenBandGrids_matchIsoCountsAndFormatLabelsCleanly() {
        assertEquals(10, IsoFrequencyGrid.centerFrequenciesHz(EqBandMode.TEN).size)
        assertEquals(15, IsoFrequencyGrid.centerFrequenciesHz(EqBandMode.FIFTEEN).size)
        assertEquals("31.5", IsoFrequencyGrid.formatFrequencyLabel(31.5f))
        assertEquals("1k", IsoFrequencyGrid.formatFrequencyLabel(1000f))
        assertEquals("12.5k", IsoFrequencyGrid.formatFrequencyLabel(12500f))
    }

    @Test
    fun interpolateGains_preservesCurveAndClampsToGainRange_noNaN() {
        val srcCenters = IsoFrequencyGrid.centerFrequenciesHz(EqBandMode.TEN)
        val srcGains = List(10) { i -> if (i == 0) 18f else 0f }
        val dst = IsoFrequencyGrid.interpolateGains(
            srcCenters,
            srcGains,
            EqBandMode.THIRTY_ONE,
            EqGainRange.DB_12
        )
        assertEquals(31, dst.size)
        assertTrue(dst.all { !it.isNaN() && it in -12f..12f })
        assertTrue(dst[2] > 10f)
    }
}
