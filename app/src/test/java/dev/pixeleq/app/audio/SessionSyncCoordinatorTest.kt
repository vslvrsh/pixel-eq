package dev.pixeleq.app.audio

import dev.pixeleq.app.domain.audioflinger.AudioFlingerSnapshot
import dev.pixeleq.app.domain.audioflinger.GlobalSessionRef
import dev.pixeleq.app.domain.audioflinger.ParsedEffectInstance
import dev.pixeleq.app.domain.audioflinger.ParsedOutputThread
import dev.pixeleq.app.domain.audioflinger.ParsedTrack
import dev.pixeleq.app.domain.model.AppSettings
import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.SessionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSyncCoordinatorTest {
    @Test
    fun antiDoubleProcessing_skipsAudioOutDTracksWhenSession0Active_attachesAudioOut15() {
        val coord = SessionSyncCoordinator(myPid = 9000, myPackageName = "dev.pixeleq.app")
        val snap = AudioFlingerSnapshot(
            clientsByPid = emptyMap(),
            globalSessions = mapOf(
                7521 to GlobalSessionRef(7521, 1, 3840, 10242, "android.uid.systemui"),
                35001 to GlobalSessionRef(35001, 1, 6306, 10697, "com.spotify.music")
            ),
            outputThreads = listOf(
                ParsedOutputThread(
                    name = "AudioOut_D", ioHandle = 13, typeName = "MIXER",
                    outputDeviceFlags = setOf("AUDIO_DEVICE_OUT_SPEAKER"),
                    streamFlags = setOf("AUDIO_OUTPUT_FLAG_PRIMARY", "AUDIO_OUTPUT_FLAG_FAST"),
                    tracks = listOf(ParsedTrack(1373, true, 3840, 10242, 7521, "d", "android.uid.systemui")),
                    effects = listOf(ParsedEffectInstance(27, 0, true, false, "Dynamics Processing", setOf(9000), false))
                ),
                ParsedOutputThread(
                    name = "AudioOut_15", ioHandle = 21, typeName = "MIXER",
                    outputDeviceFlags = setOf("AUDIO_DEVICE_OUT_SPEAKER"),
                    streamFlags = setOf("AUDIO_OUTPUT_FLAG_DEEP_BUFFER"),
                    tracks = listOf(ParsedTrack(7001, true, 6306, 10697, 35001, "1", "com.spotify.music")),
                    effects = emptyList()
                )
            )
        )
        val plan = coord.evaluate(
            snapshot = snap, settings = AppSettings(), globalMixEnabled = true,
            activeMediaDeviceKey = DeviceKey.SPEAKER, resolvedBtDeviceKey = null,
            resolvedUsbDeviceKey = null, currentlyAttachedSessions = setOf(35001),
            isInCallMode = false, nowMs = 1000L
        )
        assertEquals("AudioOut_D", plan.session0ActiveOnThread)
        assertFalse(7521 in plan.toAttach)
        assertEquals(SessionStatus.COVERED_BY_SESSION_0, plan.diagnostics.first { it.sessionId == 7521 }.status)
        assertTrue(35001 in plan.toAttach)
        assertEquals(SessionStatus.ATTACHED_UNVERIFIED, plan.diagnostics.first { it.sessionId == 35001 }.status)
    }

    @Test
    fun android18Session0Removed_promotesOutDTracks_whileKeepingRawMmapVoipExcluded() {
        val coord = SessionSyncCoordinator(myPid = 9000, myPackageName = "dev.pixeleq.app")
        val snap = AudioFlingerSnapshot(
            clientsByPid = emptyMap(),
            globalSessions = emptyMap(),
            outputThreads = listOf(
                ParsedOutputThread(
                    "AudioOut_D", 13, "MIXER", setOf("AUDIO_DEVICE_OUT_SPEAKER"),
                    setOf("AUDIO_OUTPUT_FLAG_PRIMARY"),
                    listOf(ParsedTrack(1, true, 3840, 10242, 7521, "d", "android.uid.systemui")), emptyList()
                ),
                ParsedOutputThread(
                    "AudioOut_2D", 45, "MIXER", setOf("AUDIO_DEVICE_OUT_SPEAKER"),
                    setOf("AUDIO_OUTPUT_FLAG_FAST", "AUDIO_OUTPUT_FLAG_RAW"),
                    listOf(ParsedTrack(2, true, 5000, 10500, 8001, "1", "com.game.fps")), emptyList()
                ),
                ParsedOutputThread(
                    "AudioOut_45", 69, "MIXER", setOf("AUDIO_DEVICE_OUT_EARPIECE"),
                    setOf("AUDIO_OUTPUT_FLAG_VOIP_RX"),
                    listOf(ParsedTrack(3, true, 6000, 10600, 8002, "2", "com.exteragram.messenger")), emptyList()
                )
            )
        )
        val plan = coord.evaluate(snap, AppSettings(), true, DeviceKey.SPEAKER, null, null, emptySet(), false, 1000L)
        assertNull(plan.session0ActiveOnThread)
        assertTrue(7521 in plan.toAttach)
        assertFalse(8001 in plan.toAttach)
        assertFalse(8002 in plan.toAttach)
        assertEquals(SessionStatus.UNSUPPORTED_RAW_MMAP, plan.diagnostics.first { it.threadName == "AudioOut_2D" }.status)
        assertEquals(SessionStatus.EXCLUDED_CALL_VOIP, plan.diagnostics.first { it.threadName == "AudioOut_45" }.status)
    }

    @Test
    fun dualRoutedSpeakerAndBtThread_marksBypassDualRoute_verifiesAttachedChain_andDetachesAfterTtl() {
        val coord = SessionSyncCoordinator(myPid = 9000, myPackageName = "dev.pixeleq.app", staleTtlMs = 20_000L)
        val dualSnap = AudioFlingerSnapshot(
            clientsByPid = emptyMap(),
            globalSessions = emptyMap(),
            outputThreads = listOf(
                ParsedOutputThread(
                    "AudioOut_15", 21, "MIXER",
                    setOf("AUDIO_DEVICE_OUT_SPEAKER", "AUDIO_DEVICE_OUT_BLUETOOTH_A2DP"),
                    setOf("AUDIO_OUTPUT_FLAG_DEEP_BUFFER"),
                    listOf(ParsedTrack(9, true, 7000, 10700, 40001, "4", "com.android.deskclock")),
                    listOf(ParsedEffectInstance(88, 40001, true, false, "Dynamics Processing", setOf(9000), false))
                )
            )
        )
        val plan1 = coord.evaluate(dualSnap, AppSettings(), true, "bt:buds", "bt:buds", null, setOf(40001), false, 1000L)
        val dec = plan1.diagnostics.first { it.sessionId == 40001 }
        assertTrue(dec.bypassDualRoute)
        assertEquals(SessionStatus.ATTACHED_VERIFIED, dec.status)

        val emptySnap = AudioFlingerSnapshot(emptyMap(), emptyMap(), emptyList())
        val plan2 = coord.evaluate(emptySnap, AppSettings(), true, "bt:buds", "bt:buds", null, setOf(40001), false, 25_000L)
        assertTrue(40001 in plan2.toDetach)
    }

    @Test
    fun inactiveNeverActiveMediaTrackDoesNotOverflowTtl_whilePersistentSystemSonificationPreAttaches() {
        val coord = SessionSyncCoordinator(myPid = 9000, myPackageName = "dev.pixeleq.app")
        val snap = AudioFlingerSnapshot(
            clientsByPid = emptyMap(),
            globalSessions = emptyMap(),
            outputThreads = listOf(
                ParsedOutputThread(
                    "AudioOut_D", 13, "MIXER", setOf("AUDIO_DEVICE_OUT_SPEAKER"),
                    setOf("AUDIO_OUTPUT_FLAG_PRIMARY", "AUDIO_OUTPUT_FLAG_FAST"),
                    listOf(
                        ParsedTrack(1373, false, 3840, 10242, 7521, "d", "android.uid.systemui"),
                        ParsedTrack(6671, false, 17583, 10717, 34089, "1", "com.zhiliaoapp.musically")
                    ),
                    emptyList()
                ),
                ParsedOutputThread(
                    "AudioOut_15", 21, "MIXER", setOf("AUDIO_DEVICE_OUT_SPEAKER"),
                    setOf("AUDIO_OUTPUT_FLAG_DEEP_BUFFER"),
                    emptyList(),
                    listOf(ParsedEffectInstance(723, 0, true, false, "Dynamics Processing", setOf(9000), false))
                )
            )
        )
        val plan = coord.evaluate(
            snap, AppSettings(), true, DeviceKey.SPEAKER, null, null,
            emptySet(), false, nowMs = 1_796_785_432_683L
        )
        assertEquals("AudioOut_15", plan.session0ActiveOnThread)
        assertTrue("Persistent systemui sonification on uncovered AudioOut_D should pre-attach", 7521 in plan.toAttach)
        assertFalse("Inactive never-seen media track must not attach due to Long.MIN_VALUE overflow", 34089 in plan.toAttach)
    }

    @Test
    fun immediateDetachOnSession0RecoveryOrBlacklist_andBtSpeakerNotDualRoute_andInitialPrimaryDeviceKey() {
        val coord = SessionSyncCoordinator(myPid = 9000, myPackageName = "dev.pixeleq.app", staleTtlMs = 25_000L)
        val btSpeakerSnap = AudioFlingerSnapshot(
            emptyMap(), emptyMap(),
            listOf(
                ParsedOutputThread(
                    "AudioOut_D", 13, "MIXER", setOf("AUDIO_DEVICE_OUT_SPEAKER"),
                    setOf("AUDIO_OUTPUT_FLAG_PRIMARY"), emptyList(), emptyList()
                ),
                ParsedOutputThread(
                    "AudioOut_BT", 30, "MIXER", setOf("AUDIO_DEVICE_OUT_BLUETOOTH_A2DP_SPEAKER"),
                    setOf("AUDIO_OUTPUT_FLAG_DEEP_BUFFER"),
                    listOf(ParsedTrack(10, true, 5000, 10500, 50001, "1", "com.spotify.music")), emptyList()
                )
            )
        )
        val p1 = coord.evaluate(btSpeakerSnap, AppSettings(), true, "bt:jbl", "bt:jbl", null, setOf(50001), false, 1000L)
        assertEquals(DeviceKey.SPEAKER, p1.session0DeviceKey)
        assertFalse("BLUETOOTH_A2DP_SPEAKER must not trigger dual-route bypass", p1.diagnostics.first { it.sessionId == 50001 }.bypassDualRoute)

        val p2 = coord.evaluate(
            btSpeakerSnap, AppSettings(excludedPackages = setOf("com.spotify.music")),
            true, "bt:jbl", "bt:jbl", null, setOf(50001), false, 2000L
        )
        assertTrue("Blacklisted session must detach immediately without waiting 25s TTL", 50001 in p2.toDetach)
    }
}
