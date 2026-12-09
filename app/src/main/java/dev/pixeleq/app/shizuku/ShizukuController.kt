package dev.pixeleq.app.shizuku

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.core.content.ContextCompat
import dev.pixeleq.app.BuildConfig
import dev.pixeleq.app.domain.model.DumpChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

data class ShizukuStatus(
    val binderAlive: Boolean = false,
    val permissionGranted: Boolean = false,
    val dumpPermissionGranted: Boolean = false,
    val userServiceBound: Boolean = false,
    val activeChannel: DumpChannel = DumpChannel.STANDARD_FALLBACK,
    val lastError: String? = null
)

class ShizukuController(private val context: Context) {
    private val _status = MutableStateFlow(ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile private var remoteService: IAudioFlingerDumper? = null
    @Volatile private var pendingBind: CompletableDeferred<IAudioFlingerDumper?>? = null
    private var observing = false

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, AudioFlingerUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("af_dumper")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val svc = if (binder != null && binder.pingBinder()) IAudioFlingerDumper.Stub.asInterface(binder) else null
            remoteService = svc
            pendingBind?.complete(svc)
            refreshStatus()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteService = null
            refreshStatus()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refreshStatus() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        remoteService = null
        refreshStatus()
    }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == SHIZUKU_REQ_CODE && result == PackageManager.PERMISSION_GRANTED) {
            bindUserServiceIfReady()
        }
        refreshStatus()
    }

    fun startObserving() {
        if (observing) return
        observing = true
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        refreshStatus()
        bindUserServiceIfReady()
    }

    fun stopObserving() {
        if (!observing) return
        observing = false
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        runCatching { Shizuku.unbindUserService(userServiceArgs, serviceConnection, true) }
        remoteService = null
    }

    fun requestShizukuPermission() {
        if (!Shizuku.pingBinder()) {
            _status.value = _status.value.copy(lastError = "Демон Shizuku не запущен")
            return
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            bindUserServiceIfReady()
            refreshStatus()
        } else {
            Shizuku.requestPermission(SHIZUKU_REQ_CODE)
        }
    }

    fun updateActiveChannel(channel: DumpChannel, dumpError: String? = null) {
        _status.value = _status.value.copy(activeChannel = channel, lastError = dumpError)
    }

    suspend fun grantDumpPermissionViaShizuku(): Result<Unit> = withContext(Dispatchers.IO) {
        val svc = awaitService() ?: return@withContext Result.failure(IllegalStateException("Shizuku UserService не подключён"))
        runCatching {
            val code = svc.grantDumpPermission(context.packageName)
            if (code != 0) error("pm grant завершился с кодом $code")
            refreshStatus()
        }.onFailure { err -> _status.value = _status.value.copy(lastError = err.message) }
    }

    suspend fun dumpViaUserService(): Result<String> = withContext(Dispatchers.IO) {
        val svc = awaitService() ?: return@withContext Result.failure(IllegalStateException("Shizuku UserService недоступен"))
        runCatching { svc.dumpAudioFlinger() }
            .onFailure { err -> _status.value = _status.value.copy(lastError = err.message) }
    }

    private fun bindUserServiceIfReady() {
        if (!Shizuku.pingBinder()) return
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return
        if (remoteService != null) return
        runCatching { Shizuku.bindUserService(userServiceArgs, serviceConnection) }
            .onFailure { err -> _status.value = _status.value.copy(lastError = err.message) }
    }

    private suspend fun awaitService(): IAudioFlingerDumper? {
        remoteService?.let { return it }
        if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return null
        val deferred = CompletableDeferred<IAudioFlingerDumper?>()
        pendingBind = deferred
        bindUserServiceIfReady()
        return withTimeoutOrNull(4_000L) { deferred.await() } ?: remoteService
    }

    fun refreshStatus() {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val perm = alive && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        val dumpGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.DUMP) ==
            PackageManager.PERMISSION_GRANTED
        _status.value = _status.value.copy(
            binderAlive = alive,
            permissionGranted = perm,
            dumpPermissionGranted = dumpGranted,
            userServiceBound = remoteService != null
        )
    }

    companion object {
        private const val SHIZUKU_REQ_CODE = 1707
    }
}
