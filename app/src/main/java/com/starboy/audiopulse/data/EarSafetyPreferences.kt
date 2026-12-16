package com.starboy.audiopulse.data

import android.content.Context

data class EarSafetySettings(
    val listeningWarningEnabled: Boolean,
    val firstWarningMinutes: Int,
    val breakGapMinutes: Int,
    val volumeWarningEnabled: Boolean,
    val volumeThresholdPercent: Int,
    val volumeWarningFrequency: String,
    val breakRemindersEnabled: Boolean,
    val breakReminderIntervalMinutes: Int,
    val quietHoursEnabled: Boolean,
    val quietHoursStartMinutes: Int,
    val quietHoursEndMinutes: Int,
    val notificationDeliveryEnabled: Boolean,
    val inAppBannerEnabled: Boolean
)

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

    fun readAll(): EarSafetySettings {
        return EarSafetySettings(
            listeningWarningEnabled = listeningWarningEnabled,
            firstWarningMinutes = firstWarningMinutes,
            breakGapMinutes = breakGapMinutes,
            volumeWarningEnabled = volumeWarningEnabled,
            volumeThresholdPercent = volumeThresholdPercent,
            volumeWarningFrequency = volumeWarningFrequency,
            breakRemindersEnabled = breakRemindersEnabled,
            breakReminderIntervalMinutes = breakReminderIntervalMinutes,
            quietHoursEnabled = quietHoursEnabled,
            quietHoursStartMinutes = quietHoursStartMinutes,
            quietHoursEndMinutes = quietHoursEndMinutes,
            notificationDeliveryEnabled = notificationDeliveryEnabled,
            inAppBannerEnabled = inAppBannerEnabled
        )
    }

    fun saveAll(settings: EarSafetySettings) {
        preferences.edit()
            .putBoolean(KEY_LISTENING_WARNING_ENABLED, settings.listeningWarningEnabled)
            .putInt(KEY_FIRST_WARNING_MINUTES, settings.firstWarningMinutes.coerceIn(15, 180))
            .putInt(KEY_BREAK_GAP_MINUTES, settings.breakGapMinutes.coerceIn(1, 30))
            .putBoolean(KEY_VOLUME_WARNING_ENABLED, settings.volumeWarningEnabled)
            .putInt(KEY_VOLUME_THRESHOLD_PERCENT, settings.volumeThresholdPercent.coerceIn(50, 100))
            .putString(
                KEY_VOLUME_WARNING_FREQUENCY,
                if (settings.volumeWarningFrequency in FREQUENCIES) settings.volumeWarningFrequency
                else FREQUENCY_ONCE_PER_SESSION
            )
            .putBoolean(KEY_BREAK_REMINDERS_ENABLED, settings.breakRemindersEnabled)
            .putInt(KEY_BREAK_REMINDER_INTERVAL_MINUTES, settings.breakReminderIntervalMinutes.coerceIn(5, 60))
            .putBoolean(KEY_QUIET_HOURS_ENABLED, settings.quietHoursEnabled)
            .putInt(KEY_QUIET_HOURS_START_MINUTES, settings.quietHoursStartMinutes.coerceIn(0, 1439))
            .putInt(KEY_QUIET_HOURS_END_MINUTES, settings.quietHoursEndMinutes.coerceIn(0, 1439))
            .putBoolean(KEY_NOTIFICATION_DELIVERY_ENABLED, settings.notificationDeliveryEnabled)
            .putBoolean(KEY_IN_APP_BANNER_ENABLED, settings.inAppBannerEnabled)
            .apply()
    }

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
