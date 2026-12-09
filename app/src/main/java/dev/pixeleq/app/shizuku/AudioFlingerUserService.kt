package dev.pixeleq.app.shizuku

import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

@Keep
class AudioFlingerUserService : IAudioFlingerDumper.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun dumpAudioFlinger(): String {
        val process = ProcessBuilder("dumpsys", "media.audio_flinger")
            .redirectErrorStream(true)
            .start()
        val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
        process.waitFor()
        return output
    }

    override fun grantDumpPermission(packageName: String): Int {
        if (!PACKAGE_REGEX.matches(packageName)) return -1
        val process = ProcessBuilder("pm", "grant", packageName, "android.permission.DUMP")
            .redirectErrorStream(true)
            .start()
        process.inputStream.bufferedReader().use { it.readText() }
        return process.waitFor()
    }

    companion object {
        private val PACKAGE_REGEX = Regex("^[a-zA-Z0-9._]+$")
    }
}
