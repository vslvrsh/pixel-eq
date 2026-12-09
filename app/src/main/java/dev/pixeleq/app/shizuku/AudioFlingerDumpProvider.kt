package dev.pixeleq.app.shizuku

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Debug
import android.system.Os
import android.system.OsConstants
import androidx.core.content.ContextCompat
import dev.pixeleq.app.domain.model.DumpChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.FileInputStream

class AudioFlingerDumpProvider(
    private val memfdDumper: () -> Result<String>,
    private val userServiceDumper: suspend () -> Result<String>
) {
    private val _activeChannel = MutableStateFlow(DumpChannel.STANDARD_FALLBACK)
    val activeChannel: StateFlow<DumpChannel> = _activeChannel.asStateFlow()
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    suspend fun captureDump(): Result<String> {
        val pathA = memfdDumper()
        if (pathA.isSuccess && isValidDump(pathA.getOrNull())) {
            _activeChannel.value = DumpChannel.DUMP_MEMFD
            _lastError.value = null
            return pathA
        }
        val errA = pathA.exceptionOrNull()?.let { "${it::class.simpleName}: ${it.message}" }
            ?: "empty/invalid output (len=${pathA.getOrNull()?.length ?: 0})"
        val pathB = userServiceDumper()
        if (pathB.isSuccess && isValidDump(pathB.getOrNull())) {
            _activeChannel.value = DumpChannel.SHIZUKU_USER_SERVICE
            _lastError.value = null
            return pathB
        }
        val errB = pathB.exceptionOrNull()?.let { "${it::class.simpleName}: ${it.message}" } ?: "empty"
        _activeChannel.value = DumpChannel.STANDARD_FALLBACK
        _lastError.value = "PathA(memfd): $errA | PathB(Shizuku): $errB"
        android.util.Log.w("PixelEQ", "Dump failed: ${_lastError.value}")
        return pathB.takeIf { it.isFailure } ?: pathA
    }

    private fun isValidDump(raw: String?): Boolean =
        !raw.isNullOrBlank() && raw.contains("Output thread")

    companion object {
        fun createMemfdDumper(context: Context): () -> Result<String> = {
            runCatching {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.DUMP) ==
                    PackageManager.PERMISSION_GRANTED
                if (!granted) throw SecurityException("android.permission.DUMP not granted")
                val fd = Os.memfd_create("pixeleq_af_dump", 0)
                try {
                    val ok = Debug.dumpService("media.audio_flinger", fd, emptyArray())
                    if (!ok) error("Debug.dumpService returned false")
                    Os.lseek(fd, 0L, OsConstants.SEEK_SET)
                    FileInputStream(fd).bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally {
                    runCatching { Os.close(fd) }
                }
            }
        }

        fun createDefault(context: Context, shizukuController: ShizukuController): AudioFlingerDumpProvider =
            AudioFlingerDumpProvider(
                memfdDumper = createMemfdDumper(context),
                userServiceDumper = { withContext(Dispatchers.IO) { shizukuController.dumpViaUserService() } }
            )
    }
}
