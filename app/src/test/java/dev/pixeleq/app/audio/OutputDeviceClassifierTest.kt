package dev.pixeleq.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputDeviceClassifierTest {
    @Test
    fun classifyOutputDevices_mapsBleHeadsetA2dpUsbAndSpeaker_prioritizesExternalOverSpeaker() {
        val speaker = OutputDeviceClassifier.classify(2, "Pixel 7 Pro", "")
        val ble = OutputDeviceClassifier.classify(26, "Pixel Buds Pro 2", "AA:BB:CC:DD:EE:FF")
        val usb = OutputDeviceClassifier.classify(22, "Apple USB-C DAC", "")
        assertEquals("speaker", speaker.key)
        assertEquals(OutputDeviceCategory.BT_LE_AUDIO, ble.category)
        assertTrue(ble.key.startsWith("bt:"))
        assertEquals(OutputDeviceCategory.USB_DAC, usb.category)
        assertTrue(usb.key.startsWith("usb:"))
        assertEquals(ble.key, OutputDeviceClassifier.selectPrimaryMediaDevice(listOf(speaker, ble)).key)
    }
}
