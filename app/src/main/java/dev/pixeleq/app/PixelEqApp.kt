package dev.pixeleq.app

import android.app.Application
import dev.pixeleq.app.audio.PixelEqContainer
import dev.pixeleq.app.audio.PixelEqRuntime
import kotlinx.coroutines.launch

class PixelEqApp : Application() {
    val container: PixelEqContainer by lazy { PixelEqRuntime.get(this) }

    override fun onCreate() {
        super.onCreate()
        container.appScope.launch {
            container.autoEqCatalogRepository.loadStarterCatalog()
        }
    }
}
