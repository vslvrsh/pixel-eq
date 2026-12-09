package dev.pixeleq.app.audio

import android.media.audiofx.DynamicsProcessing
import android.util.Log
import dev.pixeleq.app.domain.model.AppSettings
import dev.pixeleq.app.domain.model.DeviceKey
import dev.pixeleq.app.domain.model.DeviceProfile
import dev.pixeleq.app.domain.model.DumpChannel
import dev.pixeleq.app.domain.model.SessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs

class DynamicsProcessingEngine : AudioEngineBackend {
    private data class StageSignature(
        val preInUse: Boolean,
        val preCount: Int,
        val mbcInUse: Boolean,
        val mbcCount: Int,
        val postInUse: Boolean,
        val postCount: Int,
        val limiterInUse: Boolean
    )

    private data class BroadcastSession(val sessionId: Int, val packageName: String)

    private data class EffectHolder(
        val sessionId: Int,
        var dp: DynamicsProcessing,
        val sig: StageSignature,
        var deviceKey: String,
        var bypassDualRoute: Boolean,
        var offloadMode: Boolean,
        var offloadFallbackUsed: Boolean,
        var fromBroadcast: Boolean,
        var hasControl: Boolean = true
    )

    private val lock = Any()
    private val holders = ConcurrentHashMap<Int, EffectHolder>()
    private val broadcastSessions = ConcurrentHashMap<Int, BroadcastSession>()
    private val controlLost = ConcurrentHashMap.newKeySet<Int>()
    private val recoveryExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pixeleq-effect-recovery").apply { isDaemon = true }
    }

    @Volatile private var profiles: Map<String, DeviceProfile> = emptyMap()
    @Volatile private var settings: AppSettings = AppSettings()
    @Volatile private var halCaps: HalCapabilities = HalCapabilities()

    private val _diagnostics = MutableStateFlow(EngineDiagnosticSnapshot())
    override val diagnostics: StateFlow<EngineDiagnosticSnapshot> = _diagnostics.asStateFlow()

    override fun updateHalCapabilities(capabilities: HalCapabilities) {
        synchronized(lock) {
            halCaps = capabilities
            _diagnostics.value = _diagnostics.value.copy(halCapabilities = capabilities)
            if (settings.masterEnabled) reapplyAllLocked()
        }
    }

    override fun updateProfiles(profiles: Map<String, DeviceProfile>, settings: AppSettings) {
        synchronized(lock) {
            this.profiles = profiles
            this.settings = settings
            _diagnostics.value = _diagnostics.value.copy(masterEnabled = settings.masterEnabled)
            if (!settings.masterEnabled) {
                releaseAllHoldersLocked()
            } else {
                reapplyAllLocked()
            }
        }
    }

    override fun updateDevices(activeMedia: OutputDeviceDescriptor, connected: List<OutputDeviceDescriptor>) {
        synchronized(lock) {
            val connectedKeys = connected.map { it.key }.toSet()
            _diagnostics.value = _diagnostics.value.copy(
                activeMediaDevice = activeMedia,
                connectedDevices = connected
            )
            holders.values.forEach { h ->
                if (activeMedia.key == DeviceKey.SPEAKER || h.fromBroadcast || h.sessionId == 0 || h.deviceKey !in connectedKeys) {
                    h.deviceKey = activeMedia.key
                    h.bypassDualRoute = false
                }
            }
            if (settings.masterEnabled) reapplyAllLocked()
        }
    }

    override fun onAudioBecomingNoisy() {
        synchronized(lock) {
            val speaker = OutputDeviceDescriptor(DeviceKey.SPEAKER, "Динамик Pixel 7 Pro", OutputDeviceCategory.SPEAKER)
            _diagnostics.value = _diagnostics.value.copy(activeMediaDevice = speaker)
            holders.values.forEach { h ->
                h.deviceKey = DeviceKey.SPEAKER
                h.bypassDualRoute = false
            }
            if (settings.masterEnabled) reapplyAllLocked()
        }
    }

    override fun updateDumpChannel(channel: DumpChannel) {
        _diagnostics.value = _diagnostics.value.copy(dumpChannel = channel)
    }

    override fun applySyncPlan(plan: SyncPlan, activeMediaDevice: OutputDeviceDescriptor) {
        synchronized(lock) {
            val wantSession0 = settings.masterEnabled && settings.legacyGlobalMixEnabled
            if (wantSession0) {
                val s0Key = plan.session0DeviceKey ?: activeMediaDevice.key
                attachOrUpdateLocked(0, s0Key, plan.session0BypassDualRoute, offloadMode = false, fromBroadcast = false)
            } else {
                detachLocked(0)
            }
            for (sid in plan.toDetach) {
                if (!broadcastSessions.containsKey(sid)) detachLocked(sid)
            }
            val updatedDiagnostics = plan.diagnostics.map { dec ->
                if (!settings.masterEnabled || !dec.shouldAttach) {
                    if (!settings.masterEnabled) detachLocked(dec.sessionId)
                    dec
                } else {
                    val key = dec.targetDeviceKey ?: activeMediaDevice.key
                    val ok = attachOrUpdateLocked(
                        dec.sessionId, key, dec.bypassDualRoute, dec.offloadMode,
                        fromBroadcast = broadcastSessions.containsKey(dec.sessionId)
                    )
                    val holder = holders[dec.sessionId]
                    when {
                        !ok && dec.offloadMode -> dec.copy(status = SessionStatus.OFFLOAD_LIMITED_BYPASSED)
                        holder?.offloadFallbackUsed == true -> dec.copy(status = SessionStatus.OFFLOAD_FALLBACK_ACTIVE)
                        else -> dec
                    }
                }
            }.toMutableList()
            syncBroadcastSessionsLocked(activeMediaDevice, updatedDiagnostics)
            val offloadWarnings = updatedDiagnostics
                .filter { it.status == SessionStatus.OFFLOAD_LIMITED_BYPASSED }
                .map { it.packageName }.toSet()
            _diagnostics.value = _diagnostics.value.copy(
                activeMediaDevice = activeMediaDevice,
                session0ActiveOnThread = plan.session0ActiveOnThread,
                sessions = updatedDiagnostics,
                controlLostSessions = controlLost.toSet(),
                lastSyncMs = System.currentTimeMillis(),
                offloadWarningPackages = offloadWarnings
            )
        }
    }

    private fun syncBroadcastSessionsLocked(
        activeMediaDevice: OutputDeviceDescriptor,
        updatedDiagnostics: MutableList<SessionDecision>
    ) {
        if (!settings.masterEnabled) return
        for (bs in broadcastSessions.values) {
            if (bs.packageName in settings.excludedPackages) {
                detachLocked(bs.sessionId)
                continue
            }
            if (updatedDiagnostics.none { it.sessionId == bs.sessionId }) {
                val ok = attachOrUpdateLocked(bs.sessionId, activeMediaDevice.key, false, false, fromBroadcast = true)
                updatedDiagnostics.add(
                    SessionDecision(
                        sessionId = bs.sessionId,
                        packageName = bs.packageName.ifBlank { "session:${bs.sessionId}" },
                        threadName = "Session",
                        targetDeviceKey = activeMediaDevice.key,
                        status = if (ok) SessionStatus.ATTACHED_VERIFIED else SessionStatus.ATTACHED_UNVERIFIED,
                        shouldAttach = true,
                        offloadMode = false,
                        bypassDualRoute = false
                    )
                )
            }
        }
    }

    override fun attachFallbackBroadcastSession(
        sessionId: Int,
        packageName: String,
        activeMediaDevice: OutputDeviceDescriptor
    ) {
        if (sessionId <= 0) return
        synchronized(lock) {
            broadcastSessions[sessionId] = BroadcastSession(sessionId, packageName)
            if (packageName in settings.excludedPackages) {
                detachLocked(sessionId)
                return
            }
            if (!settings.masterEnabled) return
            attachOrUpdateLocked(sessionId, activeMediaDevice.key, bypassDualRoute = false, offloadMode = false, fromBroadcast = true)
        }
    }

    override fun detachFallbackBroadcastSession(sessionId: Int) {
        synchronized(lock) {
            broadcastSessions.remove(sessionId)
            detachLocked(sessionId)
        }
    }

    override fun currentlyAttachedSessions(): Set<Int> = holders.keys.filter { it > 0 }.toSet()

    fun trackedBroadcastSessionIds(): Set<Int> = broadcastSessions.keys.toSet()

    override fun setMasterEnabled(enabled: Boolean) {
        synchronized(lock) {
            settings = settings.copy(masterEnabled = enabled)
            _diagnostics.value = _diagnostics.value.copy(masterEnabled = enabled)
            if (!enabled) releaseAllHoldersLocked() else reapplyAllLocked()
        }
    }

    override fun releaseAll() {
        synchronized(lock) {
            broadcastSessions.clear()
            releaseAllHoldersLocked()
        }
        runCatching { recoveryExecutor.shutdownNow() }
    }

    private fun releaseAllHoldersLocked() {
        holders.keys.toList().forEach { detachLocked(it) }
        controlLost.clear()
        _diagnostics.value = _diagnostics.value.copy(controlLostSessions = emptySet())
    }

    private fun reapplyAllLocked() {
        val activeDev = _diagnostics.value.activeMediaDevice
        if (settings.masterEnabled && settings.legacyGlobalMixEnabled) {
            if (!holders.containsKey(0)) {
                attachOrUpdateLocked(0, activeDev.key, bypassDualRoute = false, offloadMode = false, fromBroadcast = false)
            }
        } else {
            detachLocked(0)
        }
        for (bs in broadcastSessions.values) {
            if (bs.packageName in settings.excludedPackages) {
                detachLocked(bs.sessionId)
            } else if (!holders.containsKey(bs.sessionId)) {
                attachOrUpdateLocked(bs.sessionId, activeDev.key, bypassDualRoute = false, offloadMode = false, fromBroadcast = true)
            }
        }
        holders.values.toList().forEach { h ->
            attachOrUpdateLocked(h.sessionId, h.deviceKey, h.bypassDualRoute, h.offloadMode, h.fromBroadcast)
        }
    }

    private fun attachOrUpdateLocked(
        sessionId: Int,
        deviceKey: String,
        bypassDualRoute: Boolean,
        offloadMode: Boolean,
        fromBroadcast: Boolean
    ): Boolean {
        val profile = profileFor(deviceKey, deviceKey)
        val firstTry = applyStagePlanLocked(sessionId, deviceKey, bypassDualRoute, offloadMode, false, fromBroadcast, profile)
        if (firstTry) return true
        if (offloadMode && settings.offloadFallbackEnabled) {
            return applyStagePlanLocked(sessionId, deviceKey, bypassDualRoute, true, true, fromBroadcast, profile)
        }
        return false
    }

    private fun applyStagePlanLocked(
        sessionId: Int,
        deviceKey: String,
        bypassDualRoute: Boolean,
        offloadMode: Boolean,
        fallback10: Boolean,
        fromBroadcast: Boolean,
        profile: DeviceProfile
    ): Boolean {
        val plan = DynamicsProcessingConfigMapper.buildStagePlan(
            profile, halCaps.maxPreEqBands, halCaps.maxPostEqBands, bypassDualRoute, fallback10
        )
        val sig = StageSignature(
            preInUse = plan.preEqEnabled && plan.preEqBands.isNotEmpty(),
            preCount = if (plan.preEqEnabled) plan.preEqBands.size else 0,
            mbcInUse = plan.mbcEnabled && plan.mbcBands.isNotEmpty(),
            mbcCount = if (plan.mbcEnabled) plan.mbcBands.size else 0,
            postInUse = plan.postEqEnabled && plan.postEqBands.isNotEmpty(),
            postCount = if (plan.postEqEnabled) plan.postEqBands.size else 0,
            limiterInUse = plan.limiterEnabled
        )
        val existing = holders[sessionId]
        val holder = if (existing != null && existing.sig == sig && existing.hasControl) {
            existing.apply {
                this.deviceKey = deviceKey; this.bypassDualRoute = bypassDualRoute
                this.offloadMode = offloadMode; this.offloadFallbackUsed = fallback10
                this.fromBroadcast = this.fromBroadcast || fromBroadcast
            }
        } else {
            detachLocked(sessionId)
            val created = createEffectHolder(sessionId, sig, deviceKey, bypassDualRoute, offloadMode, fallback10, fromBroadcast)
                ?: return false
            holders[sessionId] = created
            created
        }
        return pushStagesToEffect(holder, plan, offloadMode)
    }

    private fun createEffectHolder(
        sessionId: Int,
        sig: StageSignature,
        deviceKey: String,
        bypassDualRoute: Boolean,
        offloadMode: Boolean,
        fallback10: Boolean,
        fromBroadcast: Boolean
    ): EffectHolder? {
        var dp: DynamicsProcessing? = null
        return try {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                sig.preInUse, sig.preCount, sig.mbcInUse, sig.mbcCount,
                sig.postInUse, sig.postCount, sig.limiterInUse
            ).build()
            val priority = if (sessionId == 0) Int.MAX_VALUE else 100
            dp = DynamicsProcessing(priority, sessionId, cfg)
            dp.setControlStatusListener { _, controlGranted ->
                onControlStatusChanged(sessionId, controlGranted)
            }
            controlLost.remove(sessionId)
            EffectHolder(sessionId, dp, sig, deviceKey, bypassDualRoute, offloadMode, fallback10, fromBroadcast)
        } catch (t: Throwable) {
            runCatching { dp?.release() }
            Log.w(TAG, "Failed creating DynamicsProcessing for session=$sessionId: ${t.message}")
            _diagnostics.value = _diagnostics.value.copy(lastError = "Session $sessionId: ${t.message}")
            null
        }
    }

    private fun onControlStatusChanged(sessionId: Int, controlGranted: Boolean) {
        if (!controlGranted) {
            controlLost.add(sessionId)
            holders[sessionId]?.hasControl = false
            _diagnostics.value = _diagnostics.value.copy(controlLostSessions = controlLost.toSet())
            Log.w(TAG, "Control lost for session=$sessionId")
            return
        }
        controlLost.remove(sessionId)
        recoveryExecutor.execute {
            synchronized(lock) {
                val existing = holders[sessionId]
                _diagnostics.value = _diagnostics.value.copy(controlLostSessions = controlLost.toSet())
                if (!settings.masterEnabled || existing == null) return@synchronized
                Log.i(TAG, "Control regained for session=$sessionId; re-initializing effect")
                existing.hasControl = false
                attachOrUpdateLocked(
                    sessionId, existing.deviceKey, existing.bypassDualRoute,
                    existing.offloadMode, existing.fromBroadcast
                )
            }
        }
    }

    private fun pushStagesToEffect(holder: EffectHolder, plan: MappedDspStages, verifyReadback: Boolean): Boolean = try {
        val dp = holder.dp
        if (abs(plan.leftInputGainDb - plan.rightInputGainDb) < 0.01f) {
            dp.setInputGainAllChannelsTo(plan.leftInputGainDb)
        } else {
            dp.setInputGainbyChannel(0, plan.leftInputGainDb)
            dp.setInputGainbyChannel(1, plan.rightInputGainDb)
        }
        if (holder.sig.preInUse) {
            val preEq = DynamicsProcessing.Eq(true, true, holder.sig.preCount)
            for (i in 0 until holder.sig.preCount) {
                val b = plan.preEqBands[i]
                preEq.setBand(i, DynamicsProcessing.EqBand(true, b.cutoffHz, b.gainDb))
            }
            dp.setPreEqAllChannelsTo(preEq)
        }
        if (holder.sig.mbcInUse) {
            val mbc = DynamicsProcessing.Mbc(true, true, holder.sig.mbcCount)
            for (i in 0 until holder.sig.mbcCount) {
                val b = plan.mbcBands[i]
                mbc.setBand(
                    i,
                    DynamicsProcessing.MbcBand(
                        b.enabled, b.cutoffHz, b.attackMs, b.releaseMs, b.ratio,
                        b.thresholdDb, b.kneeWidthDb, b.noiseGateDb, b.expanderRatio, b.preGainDb, b.postGainDb
                    )
                )
            }
            dp.setMbcAllChannelsTo(mbc)
        }
        if (holder.sig.postInUse) {
            val postEq = DynamicsProcessing.Eq(true, true, holder.sig.postCount)
            for (i in 0 until holder.sig.postCount) {
                val b = plan.postEqBands[i]
                postEq.setBand(i, DynamicsProcessing.EqBand(true, b.cutoffHz, b.gainDb))
            }
            dp.setPostEqAllChannelsTo(postEq)
        }
        if (holder.sig.limiterInUse) {
            val lim = plan.limiter
            dp.setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(true, true, 0, lim.attackMs, lim.releaseMs, lim.ratio, lim.thresholdDb, 0f)
            )
        }
        val anyActive = holder.sig.preInUse || holder.sig.mbcInUse || holder.sig.postInUse || holder.sig.limiterInUse ||
            abs(plan.leftInputGainDb) >= 0.05f || abs(plan.rightInputGainDb) >= 0.05f
        dp.enabled = settings.masterEnabled && anyActive
        if (verifyReadback && !verifyOffloadReadback(dp, holder, plan)) {
            detachLocked(holder.sessionId)
            return false
        }
        true
    } catch (t: Throwable) {
        Log.w(TAG, "Failed updating DynamicsProcessing session=${holder.sessionId}: ${t.message}")
        detachLocked(holder.sessionId)
        false
    }

    private fun verifyOffloadReadback(dp: DynamicsProcessing, holder: EffectHolder, plan: MappedDspStages): Boolean {
        if (holder.sig.postInUse && plan.postEqBands.isNotEmpty()) {
            val lastIdx = plan.postEqBands.lastIndex
            if (abs(dp.getPostEqBandByChannelIndex(0, lastIdx).gain - plan.postEqBands[lastIdx].gainDb) > 1.0f) return false
        } else if (holder.sig.preInUse && plan.preEqBands.isNotEmpty()) {
            val lastIdx = plan.preEqBands.lastIndex
            if (abs(dp.getPreEqBandByChannelIndex(0, lastIdx).gain - plan.preEqBands[lastIdx].gainDb) > 1.0f) return false
        }
        return true
    }

    private fun detachLocked(sessionId: Int) {
        controlLost.remove(sessionId)
        holders.remove(sessionId)?.let { h ->
            runCatching { h.dp.setControlStatusListener(null) }
            runCatching { h.dp.enabled = false }
            runCatching { h.dp.release() }
        }
    }

    private fun profileFor(key: String, fallbackName: String): DeviceProfile =
        profiles[key] ?: profiles[DeviceKey.SPEAKER] ?: DeviceProfile.defaultFor(key, fallbackName)

    companion object {
        private const val TAG = "PixelEQ"
    }
}
