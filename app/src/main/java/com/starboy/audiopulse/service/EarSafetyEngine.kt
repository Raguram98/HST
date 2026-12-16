package com.starboy.audiopulse.service

import android.content.Context
import com.starboy.audiopulse.data.AppDatabase
import com.starboy.audiopulse.data.EarSafetyPreferences

/**
 * Tracks accumulated time with at least one headphone session active.
 *
 * A headphone connection is used as a listening proxy; this does not measure
 * actual audio playback or acoustic exposure.
 */
object EarSafetyEngine {
    suspend fun tick(
        context: Context,
        now: Long = System.currentTimeMillis()
    ): EarSafetyTimerState {
        val appContext = context.applicationContext
        val hasActiveHeadphoneSession = AppDatabase.getDatabase(appContext)
            .sessionDao()
            .getActiveSessions()
            .isNotEmpty()
        val breakGapMs = EarSafetyPreferences(appContext).breakGapMinutes * 60_000L
        val currentState = EarSafetyStateStore.read(appContext)
        val updatedState = EarSafetyTimerPolicy.update(
            state = currentState,
            hasActiveHeadphoneSession = hasActiveHeadphoneSession,
            now = now,
            breakGapMs = breakGapMs
        )

        if (updatedState != currentState) {
            EarSafetyStateStore.save(appContext, updatedState)
        }
        return updatedState
    }
}

/**
 * Pure timer rules, separated from Android APIs for deterministic unit tests.
 */
data class EarSafetyTimerState(
    val accumulatedListeningMs: Long = 0L,
    val lastActiveAt: Long = 0L,
    val inactiveSince: Long = 0L,
    val wasActive: Boolean = false
)

object EarSafetyTimerPolicy {
    // If the service misses samples, do not count the unobserved interval as listening.
    const val MAX_ACTIVE_SAMPLE_GAP_MS = 5_000L

    fun update(
        state: EarSafetyTimerState,
        hasActiveHeadphoneSession: Boolean,
        now: Long,
        breakGapMs: Long
    ): EarSafetyTimerState {
        val requiredBreakGap = breakGapMs.coerceAtLeast(1L)
        val lastActiveAt = state.lastActiveAt
        val gapSinceLastActive = if (lastActiveAt > 0L) {
            (now - lastActiveAt).coerceAtLeast(0L)
        } else {
            0L
        }

        if (!hasActiveHeadphoneSession) {
            // If the service was unavailable for at least the full break gap,
            // conservatively treat the unobserved interval as a completed break.
            if (state.wasActive && lastActiveAt > 0L &&
                gapSinceLastActive >= requiredBreakGap
            ) {
                return EarSafetyTimerState()
            }

            val inactiveSince = if (state.wasActive || state.inactiveSince <= 0L) {
                now
            } else {
                state.inactiveSince
            }
            val inactiveDuration = (now - inactiveSince).coerceAtLeast(0L)
            if (inactiveDuration >= requiredBreakGap) {
                return EarSafetyTimerState()
            }
            return state.copy(
                inactiveSince = inactiveSince,
                wasActive = false
            )
        }

        var accumulated = state.accumulatedListeningMs.coerceAtLeast(0L)
        if (state.wasActive) {
            when {
                gapSinceLastActive <= MAX_ACTIVE_SAMPLE_GAP_MS -> {
                    accumulated += gapSinceLastActive
                }
                gapSinceLastActive >= requiredBreakGap -> {
                    accumulated = 0L
                }
                // A missed sampling window is treated as a pause, not listening.
            }
        } else {
            val inactiveStart = state.inactiveSince.takeIf { it > 0L } ?: lastActiveAt
            val inactiveDuration = if (inactiveStart > 0L) {
                (now - inactiveStart).coerceAtLeast(0L)
            } else {
                0L
            }
            if (inactiveDuration >= requiredBreakGap) {
                accumulated = 0L
            }
        }

        return EarSafetyTimerState(
            accumulatedListeningMs = accumulated,
            lastActiveAt = now,
            inactiveSince = 0L,
            wasActive = true
        )
    }
}
