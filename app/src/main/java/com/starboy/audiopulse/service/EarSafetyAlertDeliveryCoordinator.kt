package com.starboy.audiopulse.service

import android.content.Context
import com.starboy.audiopulse.data.EarSafetyPreferences
import java.util.concurrent.CopyOnWriteArraySet

data class EarSafetyAlertEvent(
    val sessionId: Long,
    val hasListeningWarning: Boolean = false,
    val hasVolumeWarning: Boolean = false,
    val hasBreakReminder: Boolean = false,
    val accumulatedListeningMs: Long = 0L,
    val thresholdMinutes: Int = 0,
    val currentVolumePercent: Int = 0,
    val volumeThresholdPercent: Int = 0
) {
    fun toBannerMessage(): String {
        val messages = mutableListOf<String>()
        if (hasListeningWarning) {
            messages.add("Listening for about ${accumulatedListeningMs / 60_000L} minutes. Consider taking a break.")
        }
        if (hasVolumeWarning) {
            messages.add("Media volume is at ${currentVolumePercent}%. Your warning threshold is ${volumeThresholdPercent}%.")
        }
        if (hasBreakReminder) messages.add("You've been listening for a while. Consider taking a short break.")
        return messages.joinToString(" ")
    }

    fun toNotificationTitle(): String = when {
        hasBreakReminder && !hasListeningWarning && !hasVolumeWarning -> "Break reminder"
        hasVolumeWarning && !hasListeningWarning && !hasBreakReminder -> "High volume warning"
        else -> "Listening safety alert"
    }
}

object EarSafetyAlertEventBus {
    private val listeners = CopyOnWriteArraySet<(EarSafetyAlertEvent) -> Unit>()
    fun subscribe(listener: (EarSafetyAlertEvent) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }
    fun emit(event: EarSafetyAlertEvent) {
        listeners.forEach { listener -> runCatching { listener(event) } }
    }
}

/** Coalesces all alerts due in quiet hours into one persistent held event. */
object EarSafetyAlertDeliveryCoordinator {
    private const val PREFERENCES_NAME = "ear_safety_held_alerts"
    private const val KEY_PENDING = "held_alert_pending"
    private const val KEY_SESSION_ID = "held_alert_session_id"
    private const val KEY_TYPES = "held_alert_types"
    private const val KEY_CREATED_AT = "held_alert_created_at_ms"
    private const val LISTENING = 1
    private const val VOLUME = 2
    private const val BREAK = 4

    @Synchronized
    fun record(context: Context, now: Long, event: EarSafetyAlertEvent) {
        val prefs = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        if (isQuiet(context, now)) {
            val types = prefs.getInt(KEY_TYPES, 0) or eventTypes(event)
            prefs.edit()
                .putBoolean(KEY_PENDING, true)
                .putLong(KEY_SESSION_ID, event.sessionId)
                .putInt(KEY_TYPES, types)
                .putLong(KEY_CREATED_AT, prefs.getLong(KEY_CREATED_AT, now).takeIf { it > 0L } ?: now)
                .putLong(
                    "held_listening_ms",
                    if (event.hasListeningWarning) event.accumulatedListeningMs
                    else prefs.getLong("held_listening_ms", 0L)
                )
                .putInt(
                    "held_threshold_minutes",
                    if (event.hasListeningWarning) event.thresholdMinutes
                    else prefs.getInt("held_threshold_minutes", 0)
                )
                .putInt(
                    "held_volume_percent",
                    if (event.hasVolumeWarning) event.currentVolumePercent
                    else prefs.getInt("held_volume_percent", 0)
                )
                .putInt(
                    "held_volume_threshold_percent",
                    if (event.hasVolumeWarning) event.volumeThresholdPercent
                    else prefs.getInt("held_volume_threshold_percent", 0)
                )
                .commit()
        } else {
            emit(event)
        }
    }

    @Synchronized
    fun flushIfQuietEnded(context: Context, now: Long) {
        if (isQuiet(context, now)) return
        val prefs = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_PENDING, false)) return
        val types = prefs.getInt(KEY_TYPES, 0)
        val event = EarSafetyAlertEvent(
            sessionId = prefs.getLong(KEY_SESSION_ID, 0L),
            hasListeningWarning = types and LISTENING != 0,
            hasVolumeWarning = types and VOLUME != 0,
            hasBreakReminder = types and BREAK != 0,
            accumulatedListeningMs = prefs.getLong("held_listening_ms", 0L),
            thresholdMinutes = prefs.getInt("held_threshold_minutes", 0),
            currentVolumePercent = prefs.getInt("held_volume_percent", 0),
            volumeThresholdPercent = prefs.getInt("held_volume_threshold_percent", 0)
        )
        emit(event)
        prefs.edit().clear().commit()
    }

    private fun isQuiet(context: Context, now: Long): Boolean {
        val settings = EarSafetyPreferences(context.applicationContext)
        return QuietHoursPolicy.isQuietNow(
            now, settings.quietHoursStartMinutes, settings.quietHoursEndMinutes, settings.quietHoursEnabled
        )
    }

    private fun eventTypes(event: EarSafetyAlertEvent): Int =
        (if (event.hasListeningWarning) LISTENING else 0) or
            (if (event.hasVolumeWarning) VOLUME else 0) or
            (if (event.hasBreakReminder) BREAK else 0)

    private fun emit(event: EarSafetyAlertEvent) = EarSafetyAlertEventBus.emit(event)
}