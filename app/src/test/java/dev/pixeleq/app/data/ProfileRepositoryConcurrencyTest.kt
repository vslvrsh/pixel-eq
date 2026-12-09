package dev.pixeleq.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.DeviceProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileRepositoryConcurrencyTest {
    @Test
    fun coldStartEnsureProfile_waitsForInitialLoad_andDoesNotWipePersistedProfiles() = runTest {
        val gate = CompletableDeferred<Unit>()
        val existingBt = DeviceProfile.defaultFor("bt:buds", "Pixel Buds Pro 2").copy(channelBalanceDb = 3.5f)
        val initialJson = ProfileRepository.encodeBackupJson(
            PixelEqBackup(profiles = mapOf("bt:buds" to existingBt))
        )
        val fakeStore = DelayedFakeDataStore(initialJson, gate)
        val repo = ProfileRepository(fakeStore, backgroundScope)

        val coldWrite = async { repo.ensureProfile(DeviceKey.SPEAKER, "Speaker") }
        gate.complete(Unit)
        coldWrite.await()

        assertTrue("Persisted bt:buds profile was wiped!", "bt:buds" in repo.state.value.profiles)
        assertEquals(3.5f, repo.state.value.profiles["bt:buds"]!!.channelBalanceDb, 0.01f)
        assertTrue(DeviceKey.SPEAKER in repo.state.value.profiles)
    }

    @Test
    fun concurrentMutateProfileBandEdits_preserveAll10BandsWithoutLostUpdates() = runTest {
        val fakeStore = DelayedFakeDataStore(null, CompletableDeferred(Unit))
        val repo = ProfileRepository(fakeStore, backgroundScope)
        repo.ensureProfile(DeviceKey.SPEAKER, "Speaker")

        (0 until 10).map { idx ->
            async {
                repo.mutateProfile(DeviceKey.SPEAKER, "Speaker") { p ->
                    val next = p.graphicEq.gainsDb.toMutableList()
                    next[idx] = (idx - 5).toFloat()
                    p.copy(graphicEq = p.graphicEq.copy(gainsDb = next))
                }
            }
        }.awaitAll()

        val finalGains = repo.state.value.profiles[DeviceKey.SPEAKER]!!.graphicEq.gainsDb
        for (i in 0 until 10) {
            assertEquals("Lost update at band $i", (i - 5).toFloat(), finalGains[i], 0.01f)
        }
    }

    private class DelayedFakeDataStore(
        initialJson: String?,
        private val readGate: CompletableDeferred<Unit>
    ) : DataStore<Preferences> {
        private val backing = MutableStateFlow(
            if (initialJson != null) mutablePreferencesOf(stringPreferencesKey("pixeleq_state_json") to initialJson)
            else emptyPreferences()
        )
        override val data: Flow<Preferences> = flow {
            readGate.await()
            backing.collect { emit(it) }
        }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(backing.value)
            backing.value = next
            return next
        }
    }
}
