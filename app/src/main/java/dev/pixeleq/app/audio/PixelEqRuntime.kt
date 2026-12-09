package dev.pixeleq.app.audio

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import dev.pixeleq.app.data.AutoEqCatalogRepository
import dev.pixeleq.app.data.ProfileRepository
import dev.pixeleq.app.shizuku.AudioFlingerDumpProvider
import dev.pixeleq.app.shizuku.ShizukuController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val Context.pixelEqDataStore: DataStore<Preferences> by preferencesDataStore(name = "pixeleq_prefs")

class PixelEqContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val dataStore: DataStore<Preferences> = appContext.pixelEqDataStore
    val profileRepository: ProfileRepository = ProfileRepository(dataStore, appScope)
    val autoEqCatalogRepository: AutoEqCatalogRepository = AutoEqCatalogRepository(appContext)
    val shizukuController: ShizukuController = ShizukuController(appContext)
    val dumpProvider: AudioFlingerDumpProvider = AudioFlingerDumpProvider.createDefault(appContext, shizukuController)
    val halCapabilityProber: HalCapabilityProber = HalCapabilityProber(appContext, dataStore)
    val audioEngine: AudioEngineBackend = DynamicsProcessingEngine()
}

object PixelEqRuntime {
    @Volatile private var instance: PixelEqContainer? = null

    fun get(context: Context): PixelEqContainer =
        instance ?: synchronized(this) {
            instance ?: PixelEqContainer(context.applicationContext).also { instance = it }
        }
}
