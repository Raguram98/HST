package com.starboy.audiopulse.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import com.starboy.audiopulse.data.ConnectionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Wired plug receiver registered and owned by HeadphoneTrackingService.
 * The sticky state delivered during registration is recorded but never treated
 * as a physical disconnect/connect transition.
 */
class WiredConnectionReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "WiredConnectionReceiver"
    }

    private data class WiredDevice(
        val rawProductName: String,
        val displayName: String,
        val address: String,
        val type: Int
    )

    @Volatile
    private var lastKnownConnected: Boolean? = null

    @Volatile
    private var lastKnownDevice: WiredDevice? = null

    fun initialize(context: Context, stickyState: Int) {
        synchronized(this) {
            val currentDevices = getConnectedWiredDevices(context)
            if (currentDevices.isNotEmpty()) {
                lastKnownConnected = true
                lastKnownDevice = currentDevices.first()
            } else if (stickyState == 0 || stickyState == 1) {
                lastKnownConnected = stickyState == 1
            } else {
                lastKnownConnected = false
            }

            DiagnosticLogger.log(
                context, "tracking_service_receiver", "WIRED_STATE_INITIALIZED",
                lastKnownDevice?.displayName ?: "No wired device",
                "WIRED",
                "connected=$lastKnownConnected; stickyState=$stickyState; deviceAddress=${lastKnownDevice?.address ?: "unknown"}; rawProductName=${lastKnownDevice?.rawProductName.orEmpty()}; displayName=${lastKnownDevice?.displayName ?: "No wired device"}; foregroundState=${DiagnosticLogger.getForegroundState()}; pid=${android.os.Process.myPid()}"
            )
        }
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Intent.ACTION_HEADSET_PLUG) return

        val rawState = intent.getIntExtra("state", -1)
        if (rawState != 0 && rawState != 1) {
            DiagnosticLogger.log(
                context, "tracking_service_receiver", "WIRED_CONNECTION_EVENT",
                "Unknown Wired Device", "WIRED",
                "rawState=$rawState; deviceAddress=${WiredDeviceIdentity.WIRED_DEVICE_ADDRESS}; " +
                    "rawProductName=; displayName=Unknown Wired Device; ignored=true; foregroundState=${DiagnosticLogger.getForegroundState()}; pid=${android.os.Process.myPid()}"
            )
            return
        }

        val eventTimestamp = System.currentTimeMillis()
        val connected = rawState == 1
        val currentDevices = getConnectedWiredDevices(context)
        val currentDevice = currentDevices.firstOrNull()
        val device: WiredDevice?
        val isReplay: Boolean

        synchronized(this) {
            isReplay = lastKnownConnected == connected
            device = if (connected) {
                currentDevice ?: lastKnownDevice ?: createFallbackDevice(intent)
            } else {
                lastKnownDevice ?: currentDevice ?: createFallbackDevice(intent)
            }

            if (!isReplay) {
                lastKnownConnected = connected
                lastKnownDevice = if (connected) device else null
            }
        }

        val selectedDevice = device ?: createFallbackDevice(intent)
        val stateName = if (connected) "PLUGGED" else "UNPLUGGED"
        DiagnosticLogger.log(
            context, "tracking_service_receiver", "WIRED_CONNECTION_EVENT",
            selectedDevice.displayName, "WIRED",
            "state=$stateName; rawState=$rawState; deviceAddress=${selectedDevice.address}; rawProductName=${selectedDevice.rawProductName}; displayName=${selectedDevice.displayName}; realChange=${!isReplay}; foregroundState=${DiagnosticLogger.getForegroundState()}; pid=${android.os.Process.myPid()}",
            isReplay = isReplay
        )
        Log.d(TAG, "Wired state=$stateName replay=$isReplay device=${selectedDevice.displayName} rawProductName=${selectedDevice.rawProductName} address=${selectedDevice.address}")

        if (isReplay) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (connected) {
                    DeviceSessionManager.wiredPlugged(
                        context,
                        selectedDevice.address,
                        selectedDevice.displayName,
                        selectedDevice.rawProductName,
                        "tracking_service_receiver",
                        eventTimestamp
                    )
                } else {
                    DeviceSessionManager.disconnected(
                        context, selectedDevice.address, selectedDevice.displayName,
                        ConnectionType.WIRED, "tracking_service_receiver", "wired_unplug_event"
                    )
                }
            } catch (e: Exception) {
                DiagnosticLogger.log(
                    context, "tracking_service_receiver", "SESSION_EVENT_ERROR",
                    selectedDevice.displayName, "WIRED",
                    "deviceAddress=${selectedDevice.address}; rawProductName=${selectedDevice.rawProductName}; displayName=${selectedDevice.displayName}; error=${e.javaClass.simpleName}:${e.message}; foregroundState=${DiagnosticLogger.getForegroundState()}; pid=${android.os.Process.myPid()}"
                )
                Log.e(TAG, "Unable to process wired session event", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun createFallbackDevice(intent: Intent): WiredDevice {
        val rawProductName = intent.getStringExtra("name").orEmpty()
        val displayName = WiredDeviceName.resolve(rawProductName, Build.MODEL.orEmpty(), Build.MANUFACTURER.orEmpty())
        val type = AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        return WiredDevice(rawProductName, displayName, WiredDeviceIdentity.WIRED_DEVICE_ADDRESS, type)
    }

    private fun getConnectedWiredDevices(context: Context): List<WiredDevice> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            }
            .map { info ->
                val rawProductName = info.productName?.toString().orEmpty()
                val displayName = WiredDeviceName.resolve(
                    rawProductName,
                    Build.MODEL.orEmpty(),
                    Build.MANUFACTURER.orEmpty()
                )
                WiredDevice(
                    rawProductName,
                    displayName,
                    WiredDeviceIdentity.WIRED_DEVICE_ADDRESS,
                    info.type
                )
            }
    }
}
