package dev.pixeleq.app.domain.audioflinger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFlingerDumpParserTest {
    @Test
    fun parsesPixel7ProAndroid17Dump_separatingAudioOutD_AudioOut15_Raw_Voip_andMmap() {
        val snap = AudioFlingerDumpParser.parse(PIXEL_7_PRO_DP21_FIXTURE)
        assertEquals("android.uid.systemui", snap.globalSessions[7521]?.packageName)
        assertEquals("com.zhiliaoapp.musically", snap.globalSessions[34089]?.packageName)
        assertEquals("com.spotify.music", snap.clientsByPid[6306]?.packageName)

        val outD = snap.outputThreads.first { it.name == "AudioOut_D" }
        assertTrue("AUDIO_OUTPUT_FLAG_PRIMARY" in outD.streamFlags)
        assertEquals(setOf("AUDIO_DEVICE_OUT_SPEAKER"), outD.outputDeviceFlags)
        assertEquals(1, outD.effects.size)
        assertTrue(outD.effects.first().enabled)
        assertTrue(5334 in outD.effects.first().clientPids)
        assertTrue(outD.effects.first().halNonOffloadSkip)
        assertTrue(outD.tracks.any { it.sessionId == 7521 && it.usageHex == "d" })

        val out15 = snap.outputThreads.first { it.name == "AudioOut_15" }
        assertTrue("AUDIO_OUTPUT_FLAG_DEEP_BUFFER" in out15.streamFlags)
        assertTrue(out15.effects.isEmpty())
        assertTrue(out15.tracks.any { it.sessionId == 35001 && it.active && it.packageName == "com.spotify.music" })

        val out2d = snap.outputThreads.first { it.name == "AudioOut_2D" }
        assertTrue("AUDIO_OUTPUT_FLAG_RAW" in out2d.streamFlags)
        val outMmap = snap.outputThreads.first { it.name == "AudioMmapOut_3A" }
        assertTrue("AUDIO_OUTPUT_FLAG_MMAP_NOIRQ" in outMmap.streamFlags)
    }

    @Test
    fun handlesEmptyTruncatedOrWeirdLinesWithoutCrashing() {
        val snap = AudioFlingerDumpParser.parse(
            "Output thread 0x1, name AudioOut_X, tid 9, type 0 (MIXER):\n" +
                "  Output devices: (Empty device types)\n" +
                "  Tracks malformed\n"
        )
        assertEquals(1, snap.outputThreads.size)
        assertTrue(snap.outputThreads.first().outputDeviceFlags.isEmpty())
    }

    @Test
    fun resolvesTrackPackageFromTrackPid_evenWhenEffectClientSharesGlobalSessionRef() {
        val dump = """
Notification Clients:
   pid    uid  name
   559  10886  dev.pixeleq.app
  3840  10242  android.uid.systemui
Global session refs:
  session  cnt     pid    uid  name
     7521    1    3840  10242  android.uid.systemui
     7521    1     559  10886  dev.pixeleq.app
Output thread 0x1, name AudioOut_D, tid 1947, type 0 (MIXER):
  I/O handle: 13
  Output devices: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
  AudioStreamOut: 0x2 flags 0x6 (AUDIO_OUTPUT_FLAG_PRIMARY|AUDIO_OUTPUT_FLAG_FAST)
  1 Tracks of which 0 are active
    Type     Id Active Client(pid/uid) Session Port Id S  Flags   Format Chn mask  SRate x ST Usg CT  G db  L dB  R dB  VS dB  PortVol dB  PortMuted   Server FrmCnt  FrmRdy F Underruns  Flushed BitPerfect InternalMute SrcRestricted   Latency
       S   1373     no    3840/  10242    7521    2211 S  0x600 00000001 00000001  48000 1  1   d  4   -48    -6    -6     0          -42      false 0000B608   5825       0 f         0        0      false        false         false  107.27 k
        """.trimIndent()
        val snap = AudioFlingerDumpParser.parse(dump)
        val track = snap.outputThreads.first().tracks.first()
        assertEquals("android.uid.systemui", track.packageName)
        assertEquals("android.uid.systemui", snap.globalSessions[7521]?.packageName)
    }

    @Test
    fun parsesWrappedMultilineOutputDevicesAndStreamFlags() {
        val dump = """
Output thread 0x1, name AudioOut_15, tid 1951, type 0 (MIXER):
  I/O handle: 21
  Output devices: 0x82 (AUDIO_DEVICE_OUT_SPEAKER |
    AUDIO_DEVICE_OUT_BLUETOOTH_A2DP)
  AudioStreamOut: 0x2 flags 0x31 (AUDIO_OUTPUT_FLAG_DIRECT |
    AUDIO_OUTPUT_FLAG_COMPRESS_OFFLOAD | AUDIO_OUTPUT_FLAG_NON_BLOCKING)
  0 Effect Chains
        """.trimIndent()
        val snap = AudioFlingerDumpParser.parse(dump)
        val t = snap.outputThreads.first()
        assertEquals(setOf("AUDIO_DEVICE_OUT_SPEAKER", "AUDIO_DEVICE_OUT_BLUETOOTH_A2DP"), t.outputDeviceFlags)
        assertTrue("AUDIO_OUTPUT_FLAG_COMPRESS_OFFLOAD" in t.streamFlags)
        assertTrue("AUDIO_OUTPUT_FLAG_DIRECT" in t.streamFlags)
    }
}

private val PIXEL_7_PRO_DP21_FIXTURE = """
Notification Clients:
   pid    uid  name
  3840  10242  android.uid.systemui
  5334  10725  dev.pixeleq.app
  6306  10697  com.spotify.music
 17583  10717  com.zhiliaoapp.musically
Global session refs:
  session  cnt     pid    uid  name
     7521    1    3840  10242  android.uid.systemui
    34089    1   17583  10717  com.zhiliaoapp.musically
    35001    1    6306  10697  com.spotify.music

Output thread 0xb400007535956740, name AudioOut_D, tid 1947, type 0 (MIXER):
  I/O handle: 13
  Output devices: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
  AudioStreamOut: 0xb4000073dc336480 flags 0x6 (AUDIO_OUTPUT_FLAG_PRIMARY|AUDIO_OUTPUT_FLAG_FAST)
  2 Tracks of which 0 are active
    Type     Id Active Client(pid/uid) Session Port Id S  Flags   Format Chn mask  SRate x ST Usg CT  G db  L dB  R dB  VS dB  PortVol dB  PortMuted   Server FrmCnt  FrmRdy F Underruns  Flushed BitPerfect InternalMute SrcRestricted   Latency
       S   1373     no    3840/  10242    7521    2211 S  0x600 00000001 00000001  48000 1  1   d  4   -48    -6    -6     0          -42      false 0000B608   5825       0 f         0        0      false        false         false  107.27 k
           6671     no   17583/  10717   34089   10876 P  0x600 00000001 00000003  44100 1  3   1  0  -inf     0     0     0          -40      false 00293375   3544      80 A      1512        0      false        false         false  106.26 k
  1 Effect Chains
    1 effects for session 0
	Effect ID 27:
		Session State Registered Internal Enabled Suspended:
		00000   003   y          n        y       n
		Descriptor:
		- name: Dynamics Processing
		1 Clients:
			  Pid Priority Ctrl Locked client server
			 5334    2147483647  yes    yes      0      0
	Effect ID 27 HAL dump:
	 Do not apply effect on non-offload stream
Output thread 0xb4000075357d9740, name AudioOut_15, tid 1951, type 0 (MIXER):
  I/O handle: 21
  Output devices: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
  AudioStreamOut: 0xb4000073dc336610 flags 0x8 (AUDIO_OUTPUT_FLAG_DEEP_BUFFER)
  1 Tracks of which 1 are active
    Type     Id Active Client(pid/uid) Session Port Id S  Flags   Format Chn mask  SRate x ST Usg CT  G db  L dB  R dB  VS dB  PortVol dB  PortMuted   Server FrmCnt  FrmRdy F Underruns  Flushed BitPerfect InternalMute SrcRestricted   Latency
           7001    yes    6306/  10697   35001   11001 A  0x000 00000001 00000003  48000 1  3   1  2     0     0     0     0            0      false 00001000   4096    2048 A         0        0      false        false         false   85.00 k
  0 Effect Chains
Output thread 0xb40000753421d740, name AudioOut_2D, tid 1973, type 0 (MIXER):
  I/O handle: 45
  Output devices: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
  AudioStreamOut: 0xb4000073dc337330 flags 0x104 (AUDIO_OUTPUT_FLAG_FAST|AUDIO_OUTPUT_FLAG_RAW)
  0 Effect Chains
- Output thread 0xb40000733c34f910, name AudioMmapOut_3A, tid 16724, type 5 (MMAP_PLAYBACK):
-   I/O handle: 933
-   Output devices:  (Empty device types)
-   AudioStreamOut: 0xb4000073dc33e090 flags 0x4001 (AUDIO_OUTPUT_FLAG_DIRECT|AUDIO_OUTPUT_FLAG_MMAP_NOIRQ)
-   0 Effect Chains
""".trimIndent()
