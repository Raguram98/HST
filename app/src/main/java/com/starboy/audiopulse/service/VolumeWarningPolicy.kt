package com.starboy.audiopulse.service

import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet

data class VolumeWarningEvent(
    val sessionId: Long,
    val currentVolumePercent: Int,
    val thresholdPercent: Int
)

object VolumeWarningEventBus {
    private val listeners = CopyOnWriteArraySet<(VolumeWarningEvent) -> Unit>()

    fun subscribe(listener: (VolumeWarningEvent) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    fun emit(event: VolumeWarningEvent) {
        listeners.forEach { listener -> listener(event) }
    }
}

data class VolumeWarningState(
    val sessionId: Long = 0L,
    val warnedSessionId: Long = 0L,
    val wasAboveThreshold: Boolean = false
)

data class VolumeWarningDecision(
    val state: VolumeWarningState,
    val shouldWarn: Boolean
)

/**
 * Pure volume-warning rules. "Above threshold" means strictly greater than
 * the configured percentage. State is keyed to the logical listening period.
 */
object VolumeWarningPolicy {
    fun evaluate(
        state: VolumeWarningState,
        sessionId: Long,
        currentVolumePercent: Int,
        thresholdPercent: Int,
        enabled: Boolean,
        frequency: String
    ): VolumeWarningDecision {
        if (sessionId <= 0L) return VolumeWarningDecision(state, false)

        val isAboveThreshold = currentVolumePercent > thresholdPercent.coerceIn(50, 100)
        val wasAboveInThisSession = state.sessionId == sessionId && state.wasAboveThreshold
        var warnedSessionId = state.warnedSessionId

        val shouldWarn = enabled && isAboveThreshold && when (frequency) {
            com.starboy.audiopulse.data.EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION ->
                warnedSessionId != sessionId
            com.starboy.audiopulse.data.EarSafetyPreferences.FREQUENCY_EVERY_TIME ->
                !wasAboveInThisSession
            else -> false
        }

        if (shouldWarn &&
            frequency == com.starboy.audiopulse.data.EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION
        ) {
            warnedSessionId = sessionId
        }

        return VolumeWarningDecision(
            state = VolumeWarningState(
                sessionId = sessionId,
                warnedSessionId = warnedSessionId,
                wasAboveThreshold = isAboveThreshold
            ),
            shouldWarn = shouldWarn
        )
    }
}

/**
 * Stores warning delivery state separately from user-facing settings. The
 * logical session ID comes from EarSafetyWarningSessionStore, so short
 * reconnects do not re-arm once-per-session warnings.
 */
object VolumeWarningSessionStore {
    private const val PREFERENCES_NAME = "volume_warning_delivery"
    private const val KEY_SESSION_ID = "logical_session_id"
    private const val KEY_WARNED_SESSION_ID = "warned_session_id"
    private const val KEY_WAS_ABOVE_THRESHOLD = "was_above_threshold"

    @Synchronized
    fun processSample(
        context: Context,
        sessionId: Long,
        currentVolumePercent: Int,
        thresholdPercent: Int,
        frequency: String
    ): VolumeWarningEvent? {
        if (sessionId <= 0L) return null

        val preferences = context.applicationContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        val previousState = VolumeWarningState(
            sessionId = preferences.getLong(KEY_SESSION_ID, 0L),
            warnedSessionId = preferences.getLong(KEY_WARNED_SESSION_ID, 0L),
            wasAboveThreshold = preferences.getBoolean(KEY_WAS_ABOVE_THRESHOLD, false)
        )
        val decision = VolumeWarningPolicy.evaluate(
            state = previousState,
            sessionId = sessionId,
            currentVolumePercent = currentVolumePercent,
            thresholdPercent = thresholdPercent,
            enabled = true,
            frequency = frequency
        )

        if (decision.state != previousState) {
            preferences.edit()
                .putLong(KEY_SESSION_ID, decision.state.sessionId)
                .putLong(KEY_WARNED_SESSION_ID, decision.state.warnedSessionId)
                .putBoolean(KEY_WAS_ABOVE_THRESHOLD, decision.state.wasAboveThreshold)
                .commit()
        }

        return if (decision.shouldWarn) {
            VolumeWarningEvent(
                sessionId = sessionId,
                currentVolumePercent = currentVolumePercent,
                thresholdPercent = thresholdPercent
            )
        } else {
            null
        }
    }
}
