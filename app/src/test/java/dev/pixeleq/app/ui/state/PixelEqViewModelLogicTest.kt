package dev.pixeleq.app.ui.state

import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.DeviceProfile
import dev.pixeleq.app.domain.model.EqBandMode
import dev.pixeleq.app.domain.model.EqGainRange
import dev.pixeleq.app.domain.model.GraphicEqConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelEqViewModelLogicTest {
    @Test
    fun manualEqMutator_enforces10Bands_12DbCap_andAutoEnablesGraphicEq() {
        val legacy = DeviceProfile.defaultFor(DeviceKey.SPEAKER, "Speaker").copy(
            graphicEq = GraphicEqConfig(
                enabled = false,
                bandMode = EqBandMode.THIRTY_ONE,
                gainRange = EqGainRange.DB_24,
                gainsDb = List(31) { 20f },
                activePresetName = "Legacy"
            )
        )
        val normalized = PixelEqProfileMutator.switchBandMode(legacy, EqBandMode.THIRTY_ONE)
        assertEquals(EqBandMode.TEN, normalized.graphicEq.bandMode)
        assertEquals(10, normalized.graphicEq.gainsDb.size)
        assertEquals(EqGainRange.DB_12, normalized.graphicEq.gainRange)
        assertTrue(normalized.graphicEq.gainsDb.all { it in -12f..12f })

        val edited = PixelEqProfileMutator.updateBand(legacy, 5, 18f)
        assertTrue(edited.graphicEq.enabled)
        assertEquals(10, edited.graphicEq.gainsDb.size)
        assertEquals(12f, edited.graphicEq.gainsDb[5], 0.01f)
    }
}
