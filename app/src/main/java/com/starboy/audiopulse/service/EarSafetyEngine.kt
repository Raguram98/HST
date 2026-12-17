package com.starboy.audiopulse.service

import android.content.Context
import com.starboy.audiopulse.data.AppDatabase
import com.starboy.audiopulse.data.EarSafetyPreferences
import com.starboy.audiopulse.data.HeadphoneSession

/**
 * Tracks accumulated time with at least one headphone session active.
 *
 * A headphone connection is used as a listening proxy; this does not measure
 * actual audio playback or acoustic exposure.
 */
object EarSafetyEngine {
    private const val DIAGNOSTIC_SOURCE = "ear_safety_engine"
    private const val DIAGNOSTIC_EVENT = "EAR_SAFETY_TIMER"

    suspend fun tick(
        context: Context,
        now: Long = System.currentTimeMillis()
    ): EarSafetyTimerState {
        val appContext = context.applicationContext
        val sessionDao = AppDatabase.getDatabase(appContext).sessionDao()
        val activeSessions = sessionDao.getActiveSessions()
        val hasActiveHeadphoneSession = activeSessions.isNotEmpty()
        val breakGapMinutes = EarSafetyPreferences(appContext).breakGapMinutes
        val breakGapMs = breakGapMinutes * 60_000L
        val currentState = EarSafetyStateStore.read(appContext)
        val updatedState = EarSafetyTimerPolicy.update(
            state = currentState,
            hasActiveHeadphoneSession = hasActiveHeadphoneSession,
            now = now,
            breakGapMs = breakGapMs
        )

        if (updatedState != currentState) {
            EarSafetyStateStore.save(appContext, updatedState)
            logTimerDecisionIfChanged(
                context = appContext,
                activeSessions = activeSessions,
                currentState = currentState,
                updatedState = updatedState,
                breakGapMinutes = breakGapMinutes,
                breakGapMs = breakGapMs,
                now = now,
                sessionDao = sessionDao
            )
        }
        return updatedState
    }

    suspend fun logRecovered(context: Context, recoverySource: String) {
        val appContext = context.applicationContext
        val sessionDao = AppDatabase.getDatabase(appContext).sessionDao()
        val activeSessions = sessionDao.getActiveSessions()
        val latestSession = if (activeSessions.isEmpty()) {
            sessionDao.getAllSessionsOnce().firstOrNull()
        } else {
            null
        }
        val state = EarSafetyStateStore.read(appContext)
        val breakGapMinutes = EarSafetyPreferences(appContext).breakGapMinutes
        val now = System.currentTimeMillis()
        val gapStart = state.inactiveSince.takeIf { it > 0L } ?: state.lastActiveAt
        val gapSeconds = if (gapStart > 0L) {
            (now - gapStart).coerceAtLeast(0L) / 1_000L
        } else {
            0L
        }
        logTimerEntry(
            context = appContext,
            sessions = activeSessions,
            fallbackSession = latestSession,
            accumulatedListeningMs = state.accumulatedListeningMs,
            gapSeconds = gapSeconds,
            breakGapMinutes = breakGapMinutes,
            decision = "RECOVERED",
            now = now,
            extraDetails = "recoverySource=$recoverySource"
        )
    }

    private suspend fun logTimerDecisionIfChanged(
        context: Context,
        activeSessions: List<HeadphoneSession>,
        currentState: EarSafetyTimerState,
        updatedState: EarSafetyTimerState,
        breakGapMinutes: Int,
        breakGapMs: Long,
        now: Long,
        sessionDao: com.starboy.audiopulse.data.SessionDao
    ) {
        val gapStart = currentState.inactiveSince.takeIf { it > 0L }
            ?: currentState.lastActiveAt
        val gapMs = if (gapStart > 0L) {
            (now - gapStart).coerceAtLeast(0L)
        } else {
            0L
        }
        val requiredBreakGap = breakGapMs.coerceAtLeast(1L)
        val resetDecision = (updatedState == EarSafetyTimerState() &&
            currentState != EarSafetyTimerState()) ||
            (activeSessions.isNotEmpty() && gapMs >= requiredBreakGap &&
                (currentState.wasActive || currentState.inactiveSince > 0L))

        val fallbackSession = if (activeSessions.isEmpty()) {
            sessionDao.getAllSessionsOnce().firstOrNull()
        } else {
            null
        }
        val gapSeconds = gapMs / 1_000L

        if (resetDecision) {
            logTimerEntry(
                context = context,
                sessions = activeSessions,
                fallbackSession = fallbackSession,
                accumulatedListeningMs = currentState.accumulatedListeningMs,
                gapSeconds = gapSeconds,
                breakGapMinutes = breakGapMinutes,
                decision = "RESET",
                now = now
            )
            if (activeSessions.isNotEmpty() && updatedState.wasActive) {
                logTimerEntry(
                    context = context,
                    sessions = activeSessions,
                    fallbackSession = null,
                    accumulatedListeningMs = updatedState.accumulatedListeningMs,
                    gapSeconds = gapSeconds,
                    breakGapMinutes = breakGapMinutes,
                    decision = "STARTED",
                    now = now
                )
            }
            return
        }

        if (activeSessions.isNotEmpty() && !currentState.wasActive && updatedState.wasActive) {
            val decision = if (currentState.inactiveSince > 0L) "RESUMED" else "STARTED"
            logTimerEntry(
                context = context,
                sessions = activeSessions,
                fallbackSession = null,
                accumulatedListeningMs = updatedState.accumulatedListeningMs,
                gapSeconds = gapSeconds,
                breakGapMinutes = breakGapMinutes,
                decision = decision,
                now = now
            )
        } else if (activeSessions.isEmpty() && currentState.wasActive &&
            !updatedState.wasActive && updatedState != EarSafetyTimerState()
        ) {
            logTimerEntry(
                context = context,
                sessions = activeSessions,
                fallbackSession = fallbackSession,
                accumulatedListeningMs = updatedState.accumulatedListeningMs,
                gapSeconds = gapSeconds,
                breakGapMinutes = breakGapMinutes,
                decision = "PAUSED",
                now = now
            )
        }
    }

    private fun logTimerEntry(
        context: Context,
        sessions: List<HeadphoneSession>,
        fallbackSession: HeadphoneSession?,
        accumulatedListeningMs: Long,
        gapSeconds: Long,
        breakGapMinutes: Int,
        decision: String,
        now: Long,
        extraDetails: String = ""
    ) {
        val session = sessions.firstOrNull() ?: fallbackSession
        val sessionIds = sessions.map { it.id }.ifEmpty {
            listOfNotNull(fallbackSession?.id)
        }.joinToString(",").ifBlank { "N/A" }
        val details = buildString {
            append("accumulatedListeningSeconds=")
            append(accumulatedListeningMs.coerceAtLeast(0L) / 1_000L)
            append("; gapSeconds=")
            append(gapSeconds)
            append("; configuredBreakGapMinutes=")
            append(breakGapMinutes)
            append("; decision=")
            append(decision)
            append("; sessionId=")
            append(sessionIds)
            append("; timerTimestampMs=")
            append(now)
            if (extraDetails.isNotBlank()) {
                append("; ")
                append(extraDetails)
            }
        }
        DiagnosticLogger.log(
            context,
            DIAGNOSTIC_SOURCE,
            DIAGNOSTIC_EVENT,
            session?.deviceName ?: "N/A",
            session?.connectionType?.name ?: "APP",
            details
        )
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
