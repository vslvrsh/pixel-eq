package dev.pixeleq.app.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.pixeleq.app.R
import dev.pixeleq.app.domain.audioflinger.AudioFlingerDumpParser
import dev.pixeleq.app.domain.model.DeviceKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DspForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val syncMutex = Mutex()
    private lateinit var container: PixelEqContainer
    private lateinit var audioManager: AudioManager
    private lateinit var syncCoordinator: SessionSyncCoordinator
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var activePlaybackCount = 0
    @Volatile private var syncDebounceJob: Job? = null
    @Volatile private var activeSweepJob: Job? = null
    @Volatile private var lastActiveMediaDevice = OutputDeviceDescriptor(
        DeviceKey.SPEAKER, "Динамик Pixel 7 Pro", OutputDeviceCategory.SPEAKER
    )
    @Volatile private var lastConnectedDevices: List<OutputDeviceDescriptor> = listOf(lastActiveMediaDevice)

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            activePlaybackCount = configs.size
            scheduleDebouncedSync()
            updateActiveSweepLoop()
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refreshConnectedDevices()
            scheduleDebouncedSync()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val removedIds = removedDevices.map { it.id }.toSet()
            refreshConnectedDevices(removedIds)
            scheduleDebouncedSync(immediate = true)
        }
    }

    private val effectSessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val sid = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
            val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME).orEmpty()
            if (sid <= 0) return
            when (action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    container.audioEngine.attachFallbackBroadcastSession(sid, pkg, lastActiveMediaDevice)
                    scheduleDebouncedSync()
                }
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    container.audioEngine.detachFallbackBroadcastSession(sid)
                    scheduleDebouncedSync()
                }
            }
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                lastActiveMediaDevice = OutputDeviceDescriptor(
                    DeviceKey.SPEAKER, "Динамик Pixel 7 Pro", OutputDeviceCategory.SPEAKER
                )
                container.audioEngine.onAudioBecomingNoisy()
                refreshConnectedDevices()
                scheduleDebouncedSync(immediate = true)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        container = PixelEqRuntime.get(this)
        audioManager = getSystemService(AudioManager::class.java)
        syncCoordinator = SessionSyncCoordinator(Process.myPid(), packageName)

        ensureNotificationChannel()
        startForeground(
            NOTIFICATION_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )

        container.shizukuController.startObserving()
        refreshConnectedDevices()
        audioManager.registerAudioPlaybackCallback(playbackCallback, mainHandler)
        audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        ContextCompat.registerReceiver(this, effectSessionReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(
            this, becomingNoisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_EXPORTED
        )

        serviceScope.launch {
            val caps = container.halCapabilityProber.getOrProbe()
            container.audioEngine.updateHalCapabilities(caps)
            performSyncNow()
        }
        serviceScope.launch {
            container.profileRepository.state.collect { backup ->
                container.audioEngine.updateProfiles(backup.profiles, backup.settings)
                refreshNotification()
                scheduleDebouncedSync()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_MASTER -> {
                serviceScope.launch {
                    container.profileRepository.updateSettings { it.copy(masterEnabled = !it.masterEnabled) }
                }
            }
            ACTION_SYNC_NOW -> scheduleDebouncedSync(immediate = true)
            ACTION_REPROBE_HAL -> serviceScope.launch {
                val caps = container.halCapabilityProber.getOrProbe(forceRefresh = true)
                container.audioEngine.updateHalCapabilities(caps)
                performSyncNow()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { audioManager.unregisterAudioPlaybackCallback(playbackCallback) }
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        runCatching { unregisterReceiver(effectSessionReceiver) }
        runCatching { unregisterReceiver(becomingNoisyReceiver) }
        activeSweepJob?.cancel()
        syncDebounceJob?.cancel()
        container.audioEngine.releaseAll()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun refreshConnectedDevices(excludedIds: Set<Int> = emptySet()) {
        val rawDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.id !in excludedIds }
        val descriptors = rawDevices
            .filter { it.isSink && it.type != AudioDeviceInfo.TYPE_TELEPHONY && it.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            .map { OutputDeviceClassifier.fromAudioDeviceInfo(it) }
            .distinctBy { it.key }
        val mediaAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val routed = runCatching {
            audioManager.getAudioDevicesForAttributes(mediaAttrs)
                .filter { it.id !in excludedIds }
                .map { OutputDeviceClassifier.fromAudioDeviceInfo(it) }
        }.getOrDefault(emptyList())
        val primary = OutputDeviceClassifier.selectPrimaryMediaDevice(routed.ifEmpty { descriptors })
        lastConnectedDevices = descriptors.ifEmpty { listOf(primary) }
        lastActiveMediaDevice = primary
        container.audioEngine.updateDevices(primary, lastConnectedDevices)
        serviceScope.launch { container.profileRepository.ensureProfile(primary.key, primary.displayName) }
        refreshNotification()
    }

    private fun scheduleDebouncedSync(immediate: Boolean = false) {
        syncDebounceJob?.cancel()
        syncDebounceJob = serviceScope.launch {
            if (!immediate) delay(200L)
            performSyncNow()
        }
    }

    private fun updateActiveSweepLoop() {
        if (activePlaybackCount > 0) {
            if (activeSweepJob?.isActive != true) {
                activeSweepJob = serviceScope.launch {
                    while (isActive && activePlaybackCount > 0) {
                        delay(4_000L)
                        performSyncNow()
                    }
                }
            }
        } else {
            activeSweepJob?.cancel()
            activeSweepJob = null
        }
    }

    private suspend fun performSyncNow() = syncMutex.withLock {
        val backup = container.profileRepository.state.value
        val activeProfile = backup.profiles[lastActiveMediaDevice.key]
            ?: backup.profiles[DeviceKey.SPEAKER]
            ?: dev.pixeleq.app.domain.model.DeviceProfile.defaultFor(
                lastActiveMediaDevice.key, lastActiveMediaDevice.displayName
            )
        val inCall = audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION

        val dumpResult = container.dumpProvider.captureDump()
        val channel = container.dumpProvider.activeChannel.value
        container.audioEngine.updateDumpChannel(channel)
        container.shizukuController.updateActiveChannel(channel, container.dumpProvider.lastError.value)

        if (dumpResult.isSuccess) {
            val snapshot = AudioFlingerDumpParser.parse(dumpResult.getOrThrow())
            val btKey = lastConnectedDevices.firstOrNull {
                it.category == OutputDeviceCategory.BT_LE_AUDIO || it.category == OutputDeviceCategory.BT_CLASSIC
            }?.key
            val usbKey = lastConnectedDevices.firstOrNull {
                it.category == OutputDeviceCategory.USB_DAC || it.category == OutputDeviceCategory.WIRED
            }?.key
            val plan = syncCoordinator.evaluate(
                snapshot, backup.settings, backup.settings.legacyGlobalMixEnabled,
                lastActiveMediaDevice.key, btKey, usbKey,
                container.audioEngine.currentlyAttachedSessions(), inCall, System.currentTimeMillis()
            )
            container.audioEngine.applySyncPlan(plan, lastActiveMediaDevice)
            Log.d(TAG, "Sync OK via $channel: s0=${plan.session0ActiveOnThread} attach=${plan.toAttach.keys} detach=${plan.toDetach}")
        } else {
            val fallbackPlan = SyncPlan(
                null, lastActiveMediaDevice.key, false, emptyMap(), emptySet(), emptyList()
            )
            container.audioEngine.applySyncPlan(fallbackPlan, lastActiveMediaDevice)
        }
        refreshNotification()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID, "PixelEQ Audio Engine", NotificationManager.IMPORTANCE_LOW
        ).apply { setShowBadge(false) }
        nm.createNotificationChannel(channel)
    }

    private fun refreshNotification() {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun buildNotification(): Notification {
        val enabled = container.profileRepository.state.value.settings.masterEnabled
        val diag = container.audioEngine.diagnostics.value
        val toggleIntent = Intent(this, DspForegroundService::class.java).setAction(ACTION_TOGGLE_MASTER)
        val togglePi = PendingIntent.getService(
            this, 1, toggleIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPi = launchIntent?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val statusText = if (enabled) {
            "${lastActiveMediaDevice.displayName} • Обработка активна"
        } else {
            "${lastActiveMediaDevice.displayName} • Bypass (выкл.)"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_eq_tile)
            .setContentTitle("PixelEQ")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(contentPi)
            .addAction(0, if (enabled) "Bypass" else "Включить", togglePi)
            .build()
    }

    companion object {
        private const val TAG = "PixelEQ"
        private const val CHANNEL_ID = "pixeleq_engine_channel"
        private const val NOTIFICATION_ID = 17071
        const val ACTION_TOGGLE_MASTER = "dev.pixeleq.app.ACTION_TOGGLE_MASTER"
        const val ACTION_SYNC_NOW = "dev.pixeleq.app.ACTION_SYNC_NOW"
        const val ACTION_REPROBE_HAL = "dev.pixeleq.app.ACTION_REPROBE_HAL"

        fun start(context: Context, action: String? = null) {
            val intent = Intent(context, DspForegroundService::class.java).apply { this.action = action }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
