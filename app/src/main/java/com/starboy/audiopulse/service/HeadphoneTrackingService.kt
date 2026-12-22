package com.starboy.audiopulse.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.starboy.audiopulse.R
import com.starboy.audiopulse.data.ConnectionType
import com.starboy.audiopulse.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Keeps headphone connection listeners registered while the app UI is not visible.
 */
class HeadphoneTrackingService : Service() {
    companion object {
        private const val TAG = "HeadphoneTrackingService"
        private const val CHANNEL_ID = "headphone_tracking"
        private const val NOTIFICATION_ID = 4101
        private const val LAST_SEEN_INTERVAL_MS = 15_000L
        private const val EAR_SAFETY_TICK_INTERVAL_MS = 1_000L
    }

    private var wiredReceiver: WiredConnectionReceiver? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var listenersRegistered = false
    private var earSafetyTickLoopStarted = false
    private var earSafetyRecoveryLogScheduled = false
    private lateinit var audioManager: AudioManager
    private val heartbeatHandler = Handler(Looper.getMainLooper())
    private val earSafetyHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private var warningEventUnsubscribe: (() -> Unit)? = null
    private var volumeWarningEventUnsubscribe: (() -> Unit)? = null
    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            serviceScope.launch {
                DeviceSessionManager.refreshLastSeenForConnectedDevices(
                    applicationContext,
                    "tracking_service_last_seen_heartbeat"
                )
            }
            heartbeatHandler.postDelayed(this, LAST_SEEN_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        createNotificationChannel()
        warningEventUnsubscribe = EarSafetyWarningEventBus.subscribe { event ->
            EarSafetyWarningNotificationPublisher.publish(this, event)
        }
        volumeWarningEventUnsubscribe = VolumeWarningEventBus.subscribe { event ->
            EarSafetyWarningNotificationPublisher.publishVolume(this, event)
        }
        logLifecycle("created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // This must happen immediately; Android allows only a short window after
        // startForegroundService() before the service must enter the foreground.
        startTrackingForegroundNotification()
        logLifecycle("started; foregroundState=FOREGROUND")
        heartbeatHandler.removeCallbacks(heartbeatRunnable)
        heartbeatHandler.postDelayed(heartbeatRunnable, LAST_SEEN_INTERVAL_MS)
        val recoverySource = if (intent == null) {
            "tracking_service_system_restart"
        } else {
            "tracking_service_start"
        }
        val shouldLogRecovery = !earSafetyRecoveryLogScheduled
        if (shouldLogRecovery) {
            earSafetyRecoveryLogScheduled = true
        }
        serviceScope.launch {
            // Reconcile persisted sessions before registering callbacks. This
            // prevents an initial device-added callback from refreshing a stale
            // lastSeenAt value before restart recovery can detect the gap.
            DeviceSessionManager.reconcileFromAudioManager(
                applicationContext,
                recoverySource
            )
            if (shouldLogRecovery) {
                EarSafetyEngine.logRecovered(applicationContext, recoverySource)
            }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                if (!listenersRegistered) {
                    registerWiredReceiver()
                    registerAudioDeviceCallback()
                    listenersRegistered = true
                }
                if (!earSafetyTickLoopStarted) {
                    earSafetyTickLoopStarted = true
                    runEarSafetyTick()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        warningEventUnsubscribe?.invoke()
        warningEventUnsubscribe = null
        volumeWarningEventUnsubscribe?.invoke()
        volumeWarningEventUnsubscribe = null
        heartbeatHandler.removeCallbacks(heartbeatRunnable)
        earSafetyHandler.removeCallbacksAndMessages(null)
        earSafetyTickLoopStarted = false
        serviceScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        try {
            wiredReceiver?.let { unregisterReceiver(it) }
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Wired receiver was already unregistered", e)
        }
        audioDeviceCallback?.let {
            audioManager.unregisterAudioDeviceCallback(it)
        }
        listenersRegistered = false
        logLifecycle("destroyed")
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Deliberately do not stop the service when the user swipes the task away.
        logLifecycle("task_removed; service_kept_running=true")
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun runEarSafetyTick() {
        serviceScope.launch {
            try {
                EarSafetyEngine.tick(applicationContext)
            } catch (e: Exception) {
                Log.e(TAG, "Ear safety timer tick failed", e)
            } finally {
                if (earSafetyTickLoopStarted &&
                    serviceScope.coroutineContext[kotlinx.coroutines.Job]?.isActive == true
                ) {
                    earSafetyHandler.postDelayed(
                        { runEarSafetyTick() },
                        EAR_SAFETY_TICK_INTERVAL_MS
                    )
                }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Headphone tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent notification while AudioPulse tracks headphone connections."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun startTrackingForegroundNotification() {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_headset)
            .setContentTitle("Headphone tracking")
            .setContentText("AudioPulse is tracking your headphones.")
            .setContentIntent(contentPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun registerWiredReceiver() {
        val filter = IntentFilter(Intent.ACTION_HEADSET_PLUG)
        val stickyIntent = registerReceiver(null, filter)
        val stickyState = stickyIntent?.getIntExtra("state", -1) ?: -1

        val receiver = WiredConnectionReceiver()
        receiver.initialize(this, stickyState)
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        wiredReceiver = receiver
    }

    private fun registerAudioDeviceCallback() {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                processAudioDeviceChanges(addedDevices, connected = true)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                processAudioDeviceChanges(removedDevices, connected = false)
            }
        }
        audioDeviceCallback = callback
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    private fun processAudioDeviceChanges(devices: Array<out AudioDeviceInfo>, connected: Boolean) {
        CoroutineScope(Dispatchers.IO).launch {
            devices.filter { isTrackedHeadphone(it) }.forEach { device ->
                val wired = isWiredDevice(device)
                val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    device.address
                } else {
                    ""
                }
                val rawProductName = device.productName?.toString().orEmpty()
                val stableAddress = if (wired) {
                    WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
                } else {
                    address.takeIf { it.isNotBlank() }.orEmpty()
                }
                val deviceName = if (wired) {
                    WiredDeviceName.resolve(rawProductName, Build.MODEL.orEmpty(), Build.MANUFACTURER.orEmpty())
                } else {
                    rawProductName.takeIf { it.isNotBlank() } ?: "Bluetooth Audio Device"
                }
                val connectionType = if (wired) ConnectionType.WIRED else ConnectionType.BLUETOOTH
                val eventName = if (connected) "added" else "removed"

                DiagnosticLogger.log(
                    this@HeadphoneTrackingService,
                    "tracking_service_audio_callback",
                    "AUDIO_DEVICE_EVENT",
                    deviceName,
                    connectionType.name,
                    "event=$eventName; deviceAddress=${stableAddress.ifBlank { "unknown" }}; " +
                        (if (wired) "rawProductName=$rawProductName; displayName=$deviceName; " else "") +
                        "foregroundState=${processForegroundState()}; pid=${Process.myPid()}"
                )

                if (stableAddress.isBlank()) {
                    DiagnosticLogger.log(
                        this@HeadphoneTrackingService,
                        "tracking_service_audio_callback",
                        if (connected) "SESSION_CREATE_SKIPPED" else "SESSION_CLOSE_SKIPPED",
                        deviceName,
                        connectionType.name,
                        "reason=audio_callback_missing_device_address"
                    )
                } else if (connected) {
                    DeviceSessionManager.connected(
                        this@HeadphoneTrackingService,
                        stableAddress,
                        deviceName,
                        connectionType,
                        "tracking_service_audio_callback",
                        "audio_device_added",
                        if (wired) rawProductName else null
                    )
                } else {
                    DeviceSessionManager.disconnected(
                        this@HeadphoneTrackingService,
                        stableAddress,
                        deviceName,
                        connectionType,
                        "tracking_service_audio_callback",
                        "audio_device_removed"
                    )
                }
            }

            DeviceSessionManager.reconcileFromAudioManager(
                applicationContext,
                "tracking_service_audio_callback_reconcile"
            )
        }
    }

    private fun isTrackedHeadphone(device: AudioDeviceInfo): Boolean =
        isWiredDevice(device) ||
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))

    private fun isWiredDevice(device: AudioDeviceInfo): Boolean =
        device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES

    private fun processForegroundState(): String = try {
        val info = android.app.ActivityManager.RunningAppProcessInfo()
        android.app.ActivityManager.getMyMemoryState(info)
        when {
            info.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "FOREGROUND"
            info.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "FOREGROUND_SERVICE"
            else -> "BACKGROUND"
        }
    } catch (_: Exception) {
        "UNKNOWN"
    }

    private fun logLifecycle(callback: String) {
        DiagnosticLogger.log(
            this,
            "tracking_service",
            "SERVICE_LIFECYCLE",
            "N/A",
            "APP",
            "callback=$callback; foregroundState=${processForegroundState()}; pid=${Process.myPid()}"
        )
    }
}
