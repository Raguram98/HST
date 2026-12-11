package com.starboy.audiopulse.data

import android.content.Context

class EarSafetyPreferences(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    var listeningWarningEnabled: Boolean
        get() = preferences.getBoolean(KEY_LISTENING_WARNING_ENABLED, true)
        set(value) = preferences.edit().putBoolean(KEY_LISTENING_WARNING_ENABLED, value).apply()

    var firstWarningMinutes: Int
        get() = preferences.getInt(KEY_FIRST_WARNING_MINUTES, 60)
        set(value) = preferences.edit().putInt(KEY_FIRST_WARNING_MINUTES, value.coerceIn(15, 180)).apply()

    var breakGapMinutes: Int
        get() = preferences.getInt(KEY_BREAK_GAP_MINUTES, 5)
        set(value) = preferences.edit().putInt(KEY_BREAK_GAP_MINUTES, value.coerceIn(1, 30)).apply()

    var volumeWarningEnabled: Boolean
        get() = preferences.getBoolean(KEY_VOLUME_WARNING_ENABLED, true)
        set(value) = preferences.edit().putBoolean(KEY_VOLUME_WARNING_ENABLED, value).apply()

    var volumeThresholdPercent: Int
        get() = preferences.getInt(KEY_VOLUME_THRESHOLD_PERCENT, 80)
        set(value) = preferences.edit().putInt(KEY_VOLUME_THRESHOLD_PERCENT, value.coerceIn(50, 100)).apply()

    var volumeWarningFrequency: String
        get() = preferences.getString(KEY_VOLUME_WARNING_FREQUENCY, FREQUENCY_ONCE_PER_SESSION)
            ?: FREQUENCY_ONCE_PER_SESSION
        set(value) {
            val validValue = if (value in FREQUENCIES) value else FREQUENCY_ONCE_PER_SESSION
            preferences.edit().putString(KEY_VOLUME_WARNING_FREQUENCY, validValue).apply()
        }

    var breakRemindersEnabled: Boolean
        get() = preferences.getBoolean(KEY_BREAK_REMINDERS_ENABLED, true)
        set(value) = preferences.edit().putBoolean(KEY_BREAK_REMINDERS_ENABLED, value).apply()

    var breakReminderIntervalMinutes: Int
        get() = preferences.getInt(KEY_BREAK_REMINDER_INTERVAL_MINUTES, 15)
        set(value) = preferences.edit().putInt(
            KEY_BREAK_REMINDER_INTERVAL_MINUTES,
            value.coerceIn(5, 60)
        ).apply()

    var quietHoursEnabled: Boolean
        get() = preferences.getBoolean(KEY_QUIET_HOURS_ENABLED, true)
        set(value) = preferences.edit().putBoolean(KEY_QUIET_HOURS_ENABLED, value).apply()

    var quietHoursStartMinutes: Int
        get() = preferences.getInt(KEY_QUIET_HOURS_START_MINUTES, 22 * 60)
        set(value) = preferences.edit().putInt(KEY_QUIET_HOURS_START_MINUTES, value.coerceIn(0, 1439)).apply()

    var quietHoursEndMinutes: Int
        get() = preferences.getInt(KEY_QUIET_HOURS_END_MINUTES, 7 * 60)
        set(value) = preferences.edit().putInt(KEY_QUIET_HOURS_END_MINUTES, value.coerceIn(0, 1439)).apply()

    var notificationDeliveryEnabled: Boolean
        get() = preferences.getBoolean(KEY_NOTIFICATION_DELIVERY_ENABLED, true)
        set(value) = preferences.edit().putBoolean(KEY_NOTIFICATION_DELIVERY_ENABLED, value).apply()

    var inAppBannerEnabled: Boolean
        get() = preferences.getBoolean(KEY_IN_APP_BANNER_ENABLED, true)
        set(value) = preferences.edit().putBoolean(KEY_IN_APP_BANNER_ENABLED, value).apply()

    companion object {
        private const val PREFERENCES_NAME = "ear_safety_settings"
        private const val KEY_LISTENING_WARNING_ENABLED = "listening_warning_enabled"
        private const val KEY_FIRST_WARNING_MINUTES = "first_warning_minutes"
        private const val KEY_BREAK_GAP_MINUTES = "break_gap_minutes"
        private const val KEY_VOLUME_WARNING_ENABLED = "volume_warning_enabled"
        private const val KEY_VOLUME_THRESHOLD_PERCENT = "volume_threshold_percent"
        private const val KEY_VOLUME_WARNING_FREQUENCY = "volume_warning_frequency"
        private const val KEY_BREAK_REMINDERS_ENABLED = "break_reminders_enabled"
        private const val KEY_BREAK_REMINDER_INTERVAL_MINUTES = "break_reminder_interval_minutes"
        private const val KEY_QUIET_HOURS_ENABLED = "quiet_hours_enabled"
        private const val KEY_QUIET_HOURS_START_MINUTES = "quiet_hours_start_minutes"
        private const val KEY_QUIET_HOURS_END_MINUTES = "quiet_hours_end_minutes"
        private const val KEY_NOTIFICATION_DELIVERY_ENABLED = "notification_delivery_enabled"
        private const val KEY_IN_APP_BANNER_ENABLED = "in_app_banner_enabled"

        const val FREQUENCY_ONCE_PER_SESSION = "Once per session"
        const val FREQUENCY_EVERY_TIME = "Every time it goes above threshold"
        const val FREQUENCY_OFF = "Off"
        private val FREQUENCIES = setOf(
            FREQUENCY_ONCE_PER_SESSION,
            FREQUENCY_EVERY_TIME,
            FREQUENCY_OFF
        )
    }
}
