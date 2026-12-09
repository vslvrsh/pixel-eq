package dev.pixeleq.app.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.pixeleq.app.audio.DspForegroundService
import dev.pixeleq.app.audio.PixelEqRuntime
import kotlinx.coroutines.launch

class PixelEqTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val container = PixelEqRuntime.get(this)
        val currentlyEnabled = container.profileRepository.state.value.settings.masterEnabled
        container.appScope.launch {
            container.profileRepository.updateSettings { it.copy(masterEnabled = !currentlyEnabled) }
        }
        DspForegroundService.start(this, DspForegroundService.ACTION_SYNC_NOW)
        updateTileState(overrideEnabled = !currentlyEnabled)
    }

    private fun updateTileState(overrideEnabled: Boolean? = null) {
        val tile = qsTile ?: return
        val container = PixelEqRuntime.get(this)
        val enabled = overrideEnabled ?: container.profileRepository.state.value.settings.masterEnabled
        val deviceName = container.audioEngine.diagnostics.value.activeMediaDevice.displayName
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "PixelEQ"
        tile.subtitle = if (enabled) deviceName else "Bypass"
        tile.updateTile()
    }
}
