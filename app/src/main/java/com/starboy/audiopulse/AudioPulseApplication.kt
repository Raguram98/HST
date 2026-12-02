package com.starboy.audiopulse

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import com.starboy.audiopulse.service.WiredConnectionReceiver
import com.starboy.audiopulse.service.DiagnosticLogger
import androidx.core.content.ContextCompat

/**
 * Owns the wired-headphone receiver for the lifetime of the app process,
 * independent of whether MainActivity is visible.
 */
class AudioPulseApplication : Application() {
    private lateinit var wiredReceiver: WiredConnectionReceiver

    override fun onCreate() {
        super.onCreate()

        DiagnosticLogger.log(this, "application", "APP_LIFECYCLE", "N/A", "APP", "callback=application_onCreate")

        val filter = IntentFilter(Intent.ACTION_HEADSET_PLUG)
        val stickyIntent = registerReceiver(null, filter)
        val stickyState = stickyIntent?.getIntExtra("state", -1) ?: -1

        wiredReceiver = WiredConnectionReceiver()
        wiredReceiver.initialize(this, stickyState)

        ContextCompat.registerReceiver(
            this,
            wiredReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }
}
