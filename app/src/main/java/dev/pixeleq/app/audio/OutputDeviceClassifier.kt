package dev.pixeleq.app.audio

import android.media.AudioDeviceInfo
import dev.pixeleq.app.domain.model.DeviceKey

enum class OutputDeviceCategory {
    SPEAKER,
    WIRED,
    USB_DAC,
    BT_CLASSIC,
    BT_LE_AUDIO
}

data class OutputDeviceDescriptor(
    val key: String,
    val displayName: String,
    val category: OutputDeviceCategory
)

object OutputDeviceClassifier {
    fun classify(type: Int, productName: String?, address: String?): OutputDeviceDescriptor {
        val cleanName = productName?.trim().orEmpty()
        val cleanAddr = address?.trim().orEmpty().takeIf { it.isNotEmpty() && it != "00:00:00:00:00:00" }
        return when (type) {
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST -> {
                val id = cleanAddr ?: cleanName.ifEmpty { "le_audio" }
                OutputDeviceDescriptor(DeviceKey.bt(id), cleanName.ifEmpty { "Bluetooth LE Audio" }, OutputDeviceCategory.BT_LE_AUDIO)
            }
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_HEARING_AID -> {
                val id = cleanAddr ?: cleanName.ifEmpty { "a2dp" }
                OutputDeviceDescriptor(DeviceKey.bt(id), cleanName.ifEmpty { "Bluetooth Audio" }, OutputDeviceCategory.BT_CLASSIC)
            }
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> {
                val name = cleanName.ifEmpty { "USB-C Audio" }
                OutputDeviceDescriptor(DeviceKey.usb(name), name, OutputDeviceCategory.USB_DAC)
            }
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_LINE_ANALOG -> {
                OutputDeviceDescriptor(DeviceKey.WIRED, cleanName.ifEmpty { "Проводные наушники" }, OutputDeviceCategory.WIRED)
            }
            else -> OutputDeviceDescriptor(DeviceKey.SPEAKER, "Динамик Pixel 7 Pro", OutputDeviceCategory.SPEAKER)
        }
    }

    fun fromAudioDeviceInfo(info: AudioDeviceInfo): OutputDeviceDescriptor =
        classify(info.type, info.productName?.toString(), info.address)

    fun selectPrimaryMediaDevice(devices: List<OutputDeviceDescriptor>): OutputDeviceDescriptor {
        if (devices.isEmpty()) return OutputDeviceDescriptor(DeviceKey.SPEAKER, "Динамик Pixel 7 Pro", OutputDeviceCategory.SPEAKER)
        return devices.firstOrNull { it.category == OutputDeviceCategory.BT_LE_AUDIO }
            ?: devices.firstOrNull { it.category == OutputDeviceCategory.BT_CLASSIC }
            ?: devices.firstOrNull { it.category == OutputDeviceCategory.USB_DAC }
            ?: devices.firstOrNull { it.category == OutputDeviceCategory.WIRED }
            ?: devices.first()
    }
}
