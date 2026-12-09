package dev.pixeleq.app.audio

import dev.pixeleq.app.domain.audioflinger.AudioFlingerSnapshot
import dev.pixeleq.app.domain.audioflinger.ParsedOutputThread
import dev.pixeleq.app.domain.model.AppSettings
import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.SessionStatus

data class SessionDecision(
    val sessionId: Int,
    val packageName: String,
    val threadName: String,
    val targetDeviceKey: String?,
    val status: SessionStatus,
    val shouldAttach: Boolean,
    val offloadMode: Boolean,
    val bypassDualRoute: Boolean
)

data class SyncPlan(
    val session0ActiveOnThread: String?,
    val session0DeviceKey: String?,
    val session0BypassDualRoute: Boolean,
    val toAttach: Map<Int, SessionDecision>,
    val toDetach: Set<Int>,
    val diagnostics: List<SessionDecision>
)

class SessionSyncCoordinator(
    private val myPid: Int,
    private val myPackageName: String,
    private val staleTtlMs: Long = 25_000L
) {
    private val lastActiveMs = mutableMapOf<Int, Long>()

    fun evaluate(
        snapshot: AudioFlingerSnapshot,
        settings: AppSettings,
        globalMixEnabled: Boolean,
        activeMediaDeviceKey: String,
        resolvedBtDeviceKey: String?,
        resolvedUsbDeviceKey: String?,
        currentlyAttachedSessions: Set<Int>,
        isInCallMode: Boolean,
        nowMs: Long
    ): SyncPlan {
        val session0Thread = if (globalMixEnabled && !isInCallMode) {
            snapshot.outputThreads.firstOrNull { thread ->
                thread.effects.any { it.sessionId == 0 && it.enabled && !it.suspended && myPid in it.clientPids }
            }
        } else null
        val session0Route = (session0Thread ?: snapshot.outputThreads.firstOrNull {
            "AUDIO_OUTPUT_FLAG_PRIMARY" in it.streamFlags
        })?.let {
            resolveThreadDevice(it, activeMediaDeviceKey, resolvedBtDeviceKey, resolvedUsbDeviceKey)
        }
        val toAttach = linkedMapOf<Int, SessionDecision>()
        val immediateDetach = mutableSetOf<Int>()
        val diagnostics = mutableListOf<SessionDecision>()
        for (thread in snapshot.outputThreads) {
            val threadRoute = resolveThreadDevice(thread, activeMediaDeviceKey, resolvedBtDeviceKey, resolvedUsbDeviceKey)
            val isCallThread = isCallOrTelephonyThread(thread)
            val isUnsupportedThread = "AUDIO_OUTPUT_FLAG_RAW" in thread.streamFlags ||
                "AUDIO_OUTPUT_FLAG_MMAP_NOIRQ" in thread.streamFlags
            val isOffloadThread = "AUDIO_OUTPUT_FLAG_COMPRESS_OFFLOAD" in thread.streamFlags
            val isFastOnlySkipped = settings.skipFastTracks &&
                "AUDIO_OUTPUT_FLAG_FAST" in thread.streamFlags &&
                "AUDIO_OUTPUT_FLAG_PRIMARY" !in thread.streamFlags
            val coveredBySession0 = session0Thread != null && thread.name == session0Thread.name

            for (track in thread.tracks) {
                val sid = track.sessionId
                if (sid <= 0) continue
                val pkg = track.packageName ?: snapshot.globalSessions[sid]?.packageName ?: "uid:${track.uid}"
                if (pkg == myPackageName) continue

                val isVoiceUsage = track.usageHex == "2" || track.usageHex == "3"
                val decision = when {
                    isInCallMode || isCallThread || isVoiceUsage -> SessionDecision(
                        sid, pkg, thread.name, threadRoute.deviceKey,
                        SessionStatus.EXCLUDED_CALL_VOIP, false, isOffloadThread, threadRoute.isDualRoute
                    )
                    pkg in settings.excludedPackages -> SessionDecision(
                        sid, pkg, thread.name, threadRoute.deviceKey,
                        SessionStatus.EXCLUDED_BLACKLIST, false, isOffloadThread, threadRoute.isDualRoute
                    )
                    isUnsupportedThread || isFastOnlySkipped -> SessionDecision(
                        sid, pkg, thread.name, threadRoute.deviceKey,
                        SessionStatus.UNSUPPORTED_RAW_MMAP, false, isOffloadThread, threadRoute.isDualRoute
                    )
                    coveredBySession0 -> SessionDecision(
                        sid, pkg, thread.name, threadRoute.deviceKey,
                        SessionStatus.COVERED_BY_SESSION_0, false, false, threadRoute.isDualRoute
                    )
                    else -> {
                        if (track.active) lastActiveMs[sid] = nowMs
                        val lastSeen = lastActiveMs[sid]
                        val isPersistentSystemSonification = track.usageHex == "d" &&
                            "AUDIO_OUTPUT_FLAG_PRIMARY" in thread.streamFlags
                        val recentlyActive = track.active ||
                            isPersistentSystemSonification ||
                            (lastSeen != null && (nowMs - lastSeen) <= staleTtlMs)
                        if (!recentlyActive && sid !in currentlyAttachedSessions) continue
                        val verified = thread.effects.any {
                            it.sessionId == sid && !it.suspended && myPid in it.clientPids &&
                                (it.enabled || (isPersistentSystemSonification && !track.active))
                        }
                        val status = when {
                            isOffloadThread && !verified && sid in currentlyAttachedSessions ->
                                SessionStatus.OFFLOAD_LIMITED_BYPASSED
                            verified -> SessionStatus.ATTACHED_VERIFIED
                            else -> SessionStatus.ATTACHED_UNVERIFIED
                        }
                        val d = SessionDecision(
                            sid, pkg, thread.name, threadRoute.deviceKey, status,
                            recentlyActive, isOffloadThread, threadRoute.isDualRoute
                        )
                        if (recentlyActive) toAttach[sid] = d
                        d
                    }
                }
                if (!decision.shouldAttach && sid in currentlyAttachedSessions) {
                    immediateDetach.add(sid)
                }
                diagnostics.add(decision)
            }
        }
        val toDetach = mutableSetOf<Int>()
        for (sid in currentlyAttachedSessions) {
            if (sid !in toAttach) {
                val last = lastActiveMs[sid]
                val expired = last == null || (nowMs - last) > staleTtlMs
                val goneFromGlobal = snapshot.globalSessions.isNotEmpty() && sid !in snapshot.globalSessions
                if (sid in immediateDetach || isInCallMode || expired || goneFromGlobal) {
                    toDetach.add(sid)
                    lastActiveMs.remove(sid)
                }
            }
        }
        return SyncPlan(
            session0ActiveOnThread = session0Thread?.name,
            session0DeviceKey = session0Route?.deviceKey,
            session0BypassDualRoute = session0Route?.isDualRoute ?: false,
            toAttach = toAttach,
            toDetach = toDetach,
            diagnostics = diagnostics.distinctBy { "${it.threadName}:${it.sessionId}" }
        )
    }

    private data class ThreadDeviceRoute(val deviceKey: String, val isDualRoute: Boolean)

    private fun isCallOrTelephonyThread(thread: ParsedOutputThread): Boolean =
        "AUDIO_OUTPUT_FLAG_VOIP_RX" in thread.streamFlags ||
            "AUDIO_OUTPUT_FLAG_INCALL_MUSIC" in thread.streamFlags ||
            thread.outputDeviceFlags.any { it.contains("TELEPHONY") }

    private fun resolveThreadDevice(
        thread: ParsedOutputThread,
        activeMediaDeviceKey: String,
        btKey: String?,
        usbKey: String?
    ): ThreadDeviceRoute {
        val flags = thread.outputDeviceFlags
        val hasBuiltInSpeaker = flags.any {
            it == "AUDIO_DEVICE_OUT_SPEAKER" ||
                it == "AUDIO_DEVICE_OUT_SPEAKER_SAFE" ||
                it == "AUDIO_DEVICE_OUT_EARPIECE"
        }
        val hasBt = flags.any { it.contains("BLUETOOTH") || it.contains("BLE_") }
        val hasUsbOrWired = flags.any { it.contains("USB") || it.contains("WIRED") }
        val isDual = hasBuiltInSpeaker && (hasBt || hasUsbOrWired)
        val key = when {
            hasBt -> btKey ?: activeMediaDeviceKey
            hasUsbOrWired -> usbKey ?: DeviceKey.WIRED
            hasBuiltInSpeaker -> DeviceKey.SPEAKER
            else -> activeMediaDeviceKey
        }
        return ThreadDeviceRoute(key, isDual)
    }
}
