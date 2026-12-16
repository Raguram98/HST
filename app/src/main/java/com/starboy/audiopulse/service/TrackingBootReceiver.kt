package com.starboy.audiopulse.service

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Restarts headphone tracking after a normal device reboot.
 */
class TrackingBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.i(TAG, "Tracking service not restarted because Bluetooth permission is not granted")
            return
        }

        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, HeadphoneTrackingService::class.java)
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unable to restart headphone tracking after boot", e)
        }
    }

    companion object {
        private const val TAG = "TrackingBootReceiver"
    }
}
