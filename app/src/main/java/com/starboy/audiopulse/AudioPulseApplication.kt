package com.starboy.audiopulse

import android.app.Application
import com.starboy.audiopulse.service.DiagnosticLogger

/**
 * Application-level initialization only.
 * Headphone event listeners are owned by HeadphoneTrackingService.
 */
class AudioPulseApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.log(
            this,
            "application",
            "APP_LIFECYCLE",
            "N/A",
            "APP",
            "callback=application_onCreate"
        )
    }
}
