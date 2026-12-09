package dev.pixeleq.app.shizuku

import dev.pixeleq.app.domain.model.DumpChannel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFlingerDumpProviderTest {
    @Test
    fun prefersMemfdPathA_fallsBackToShizukuUserServicePathB_thenStandardPathC() = runTest {
        var memfdOk = true
        var shizukuOk = true
        val provider = AudioFlingerDumpProvider(
            memfdDumper = {
                if (memfdOk) Result.success("Output thread 0x1, name AudioOut_D")
                else Result.failure(SecurityException("SELinux"))
            },
            userServiceDumper = {
                if (shizukuOk) Result.success("Output thread 0x2, name AudioOut_15")
                else Result.failure(IllegalStateException("Disconnected"))
            }
        )
        assertEquals("Output thread 0x1, name AudioOut_D", provider.captureDump().getOrThrow())
        assertEquals(DumpChannel.DUMP_MEMFD, provider.activeChannel.value)

        memfdOk = false
        assertEquals("Output thread 0x2, name AudioOut_15", provider.captureDump().getOrThrow())
        assertEquals(DumpChannel.SHIZUKU_USER_SERVICE, provider.activeChannel.value)

        shizukuOk = false
        assertTrue(provider.captureDump().isFailure)
        assertEquals(DumpChannel.STANDARD_FALLBACK, provider.activeChannel.value)
    }
}
