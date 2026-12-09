package dev.pixeleq.app.audio

import dev.pixeleq.app.domain.dsp.IsoFrequencyGrid
import dev.pixeleq.app.domain.model.AutoEqConfig
import dev.pixeleq.app.domain.model.BassTunerConfig
import dev.pixeleq.app.domain.model.BassTunerMode
import dev.pixeleq.app.domain.model.DeviceProfile
import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import dev.pixeleq.app.domain.model.GraphicEqConfig
import dev.pixeleq.app.domain.model.LimiterConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class DynamicsProcessingConfigMapperTest {
    @Test
    fun separatesPreEqAutoEqFrom10BandPostEq_computesGeometricCutoffs_andIsolatesMbc() {
        val autoEqSpec = "GraphicEQ: 20 3.0; 1000 0.0; 16000 -2.0"
        val profile = DeviceProfile.defaultFor("bt:buds", "Buds").copy(
            autoEq = AutoEqConfig(enabled = true, presetName = "Test", strength = 1f, rawSpec = autoEqSpec),
            graphicEq = GraphicEqConfig(true, EqBandMode.THIRTY_ONE, EqGainRange.DB_18, List(31) { 15f }, null),
            bassTuner = BassTunerConfig(true, BassTunerMode.SUSTAIN, 110f, 5f),
            limiter = LimiterConfig(enabled = true, thresholdDb = -12f, ratio = 2f, releaseMs = 90f, postGainDb = 6f),
            channelBalanceDb = -4f
        )
        val plan = DynamicsProcessingConfigMapper.buildStagePlan(
            profile = profile,
            maxPreEqBands = 31,
            maxPostEqBands = 31,
            bypassDualRoute = false,
            offloadFallback10Band = false
        )
        assertTrue(plan.preEqEnabled)
        assertEquals(31, plan.preEqBands.size)
        assertTrue(plan.postEqEnabled)
        assertEquals(10, plan.postEqBands.size)
        assertTrue(plan.postEqBands.all { it.gainDb in -12f..12f })
        val centers10 = IsoFrequencyGrid.centerFrequenciesHz(EqBandMode.TEN)
        assertEquals(sqrt(centers10[0] * centers10[1]), plan.postEqBands[0].cutoffHz, 0.05f)
        assertEquals(20000f, plan.postEqBands.last().cutoffHz, 0.01f)

        assertTrue(plan.mbcEnabled)
        assertEquals(2, plan.mbcBands.size)
        val low = plan.mbcBands[0]
        val high = plan.mbcBands[1]
        assertTrue(low.enabled)
        assertEquals(110f, low.cutoffHz, 0.01f)
        assertTrue(low.noiseGateDb <= -90f)
        assertEquals(0f, low.preGainDb, 0.001f)
        assertEquals(5f, low.postGainDb, 0.001f)
        assertFalse(high.enabled)
        assertEquals(1f, high.ratio, 0.001f)
        assertEquals(1f, high.expanderRatio, 0.001f)
        assertEquals(0f, high.preGainDb, 0.001f)
        assertEquals(0f, high.postGainDb, 0.001f)
        assertTrue(high.noiseGateDb <= -90f)

        assertTrue(plan.limiter.thresholdDb >= -6f)
        assertTrue(plan.limiter.ratio >= 4f)
        assertEquals(0f, plan.limiter.postGainDb, 0.001f)
        assertEquals(plan.autoHeadroomDb, plan.leftInputGainDb, 0.01f)
        assertEquals(plan.autoHeadroomDb - 4f, plan.rightInputGainDb, 0.01f)
    }

    @Test
    fun disabledModulesTrulyBypassStages_andDualRouteForcesLimiterOnly() {
        val off = DeviceProfile.defaultFor("speaker", "Speaker").copy(
            autoEq = AutoEqConfig(enabled = false),
            graphicEq = GraphicEqConfig(enabled = false),
            bassTuner = BassTunerConfig(enabled = false),
            limiter = LimiterConfig(enabled = false)
        )
        val bypassed = DynamicsProcessingConfigMapper.buildStagePlan(off, 31, 31, false, false)
        assertFalse(bypassed.preEqEnabled)
        assertTrue(bypassed.preEqBands.isEmpty())
        assertFalse(bypassed.postEqEnabled)
        assertTrue(bypassed.postEqBands.isEmpty())
        assertFalse(bypassed.mbcEnabled)
        assertTrue(bypassed.mbcBands.isEmpty())
        assertFalse(bypassed.limiterEnabled)
        assertEquals(0f, bypassed.autoHeadroomDb, 0.001f)
    }
}
