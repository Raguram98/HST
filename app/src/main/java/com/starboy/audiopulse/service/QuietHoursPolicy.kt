package com.starboy.audiopulse.service

import java.util.Calendar
import java.util.TimeZone

/** Quiet-hours calculations use the device's current local time and timezone. */
object QuietHoursPolicy {
    fun isQuietAtMinute(nowMinute: Int, startMinute: Int, endMinute: Int, enabled: Boolean): Boolean {
        if (!enabled) return false
        val now = nowMinute.coerceIn(0, 1439)
        val start = startMinute.coerceIn(0, 1439)
        val end = endMinute.coerceIn(0, 1439)
        // Equal endpoints remain an intentionally unresolved setting; safe default is off.
        if (start == end) return false
        return if (start > end) now >= start || now < end else now >= start && now < end
    }

    fun isQuietNow(now: Long, startMinute: Int, endMinute: Int, enabled: Boolean): Boolean {
        val calendar = Calendar.getInstance(TimeZone.getDefault()).apply { timeInMillis = now }
        val minute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        return isQuietAtMinute(minute, startMinute, endMinute, enabled)
    }
}