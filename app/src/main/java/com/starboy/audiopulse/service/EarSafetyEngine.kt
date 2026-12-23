package com.starboy.audiopulse.service

import android.content.Context
import android.media.AudioManager
import kotlin.math.roundToInt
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
    private const val HEARTBEAT_INTERVAL_MS = 10_000L

    private var lastHeartbeatAt: Long? = null

    suspend fun tick(
        context: Context,
        now: Long = System.currentTimeMillis()
    ): EarSafetyTimerState {
        val appContext = context.applicationContext
        EarSafetyAlertDeliveryCoordinator.flushIfQuietEnded(appContext, now)
        val sessionDao = AppDatabase.getDatabase(appContext).sessionDao()
        val activeSessions = sessionDao.getActiveSessions()
        val hasActiveHeadphoneSession = activeSessions.isNotEmpty()
        val earSafetyPreferences = EarSafetyPreferences(appContext)
        val breakGapMinutes = earSafetyPreferences.breakGapMinutes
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

        if (hasActiveHeadphoneSession) {
            val warningSessionId = EarSafetyWarningSessionStore.resolveSessionId(
                context = appContext,
                currentState = currentState,
                updatedState = updatedState,
                activeDatabaseSessionId = activeSessions.first().id,
                now = now,
                breakGapMs = breakGapMs
            )
            val warningThresholdMs = earSafetyPreferences.firstWarningMinutes * 60_000L
            if (earSafetyPreferences.listeningWarningEnabled &&
                EarSafetyWarningSessionStore.markFirstWarningDelivered(
                    context = appContext,
                    sessionId = warningSessionId,
                    accumulatedListeningMs = updatedState.accumulatedListeningMs,
                    thresholdMs = warningThresholdMs
                )
            ) {
                EarSafetyAlertDeliveryCoordinator.record(
                    context = appContext,
                    now = now,
                    event = EarSafetyAlertEvent(
                        sessionId = warningSessionId,
                        hasListeningWarning = true,
                        accumulatedListeningMs = updatedState.accumulatedListeningMs,
                        thresholdMinutes = earSafetyPreferences.firstWarningMinutes
                    )
                )
            }

            if (earSafetyPreferences.listeningWarningEnabled &&
                earSafetyPreferences.breakRemindersEnabled &&
                EarSafetyWarningSessionStore.wasFirstWarningDelivered(appContext, warningSessionId)
            ) {
                BreakReminderSessionStore.startIfNeeded(
                    context = appContext,
                    sessionId = warningSessionId,
                    now = now
                )
            }

            if (earSafetyPreferences.breakRemindersEnabled) {
                val reminder = BreakReminderSessionStore.poll(
                    context = appContext,
                    sessionId = warningSessionId,
                    now = now,
                    intervalMinutes = earSafetyPreferences.breakReminderIntervalMinutes
                )
                if (reminder) {
                    EarSafetyAlertDeliveryCoordinator.record(
                        context = appContext,
                        now = now,
                        event = EarSafetyAlertEvent(
                            sessionId = warningSessionId,
                            hasBreakReminder = true
                        )
                    )
                }
            } else {
                BreakReminderSessionStore.clear(appContext)
            }

            if (earSafetyPreferences.volumeWarningEnabled) {
                val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                if (maxVolume > 0) {
                    val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    val volumePercent = ((currentVolume.toFloat() / maxVolume) * 100f)
                        .roundToInt()
                        .coerceIn(0, 100)
                    val volumeWarningEvent = VolumeWarningSessionStore.processSample(
                        context = appContext,
                        sessionId = warningSessionId,
                        currentVolumePercent = volumePercent,
                        thresholdPercent = earSafetyPreferences.volumeThresholdPercent,
                        frequency = earSafetyPreferences.volumeWarningFrequency
                    )
                    if (volumeWarningEvent != null) {
                        EarSafetyAlertDeliveryCoordinator.record(
                            context = appContext,
                            now = now,
                            event = EarSafetyAlertEvent(
                                sessionId = volumeWarningEvent.sessionId,
                                hasVolumeWarning = true,
                                currentVolumePercent = volumeWarningEvent.currentVolumePercent,
                                volumeThresholdPercent = volumeWarningEvent.thresholdPercent
                            )
                        )
                    }
                }
            }
        }

        if (!hasActiveHeadphoneSession && updatedState == EarSafetyTimerState()) {
            BreakReminderSessionStore.clear(appContext)
        }
        if (shouldLogHeartbeat(hasActiveHeadphoneSession, now)) {
            val gapSinceLastSampleSeconds = if (currentState.lastActiveAt > 0L) {
                (now - currentState.lastActiveAt).coerceAtLeast(0L) / 1_000L
            } else {
                0L
            }
            logTimerEntry(
                context = appContext,
                sessions = activeSessions,
                fallbackSession = null,
                accumulatedListeningMs = updatedState.accumulatedListeningMs,
                gapSeconds = gapSinceLastSampleSeconds,
                breakGapMinutes = breakGapMinutes,
                decision = "HEARTBEAT",
                now = now
            )
        }
        return updatedState
    }

    private fun shouldLogHeartbeat(hasActiveHeadphoneSession: Boolean, now: Long): Boolean {
        synchronized(this) {
            if (!hasActiveHeadphoneSession) {
                lastHeartbeatAt = null
                return false
            }

            val previousHeartbeatAt = lastHeartbeatAt
            if (previousHeartbeatAt == null || now < previousHeartbeatAt) {
                lastHeartbeatAt = now
                return false
            }

            if (now - previousHeartbeatAt >= HEARTBEAT_INTERVAL_MS) {
                lastHeartbeatAt = now
                return true
            }
            return false
        }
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
            (activeSessions.isNotEmpty() && !currentState.wasActive &&
                currentState.inactiveSince > 0L && gapMs >= requiredBreakGap)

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

/**
 * Persists the logical listening-session ID and the session ID for which the
 * first listening warning has already been emitted. A short reconnect keeps
 * the same logical ID even though Room creates a new physical connection row.
 */
object EarSafetyWarningSessionStore {
    private const val PREFERENCES_NAME = "ear_safety_warning_delivery"
    private const val KEY_CURRENT_SESSION_ID = "current_listening_session_id"
    private const val KEY_WARNED_SESSION_ID = "first_warning_session_id"

    @Synchronized
    fun resolveSessionId(
        context: Context,
        currentState: EarSafetyTimerState,
        updatedState: EarSafetyTimerState,
        activeDatabaseSessionId: Long,
        now: Long,
        breakGapMs: Long
    ): Long {
        val preferences = context.applicationContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        val storedSessionId = preferences.getLong(KEY_CURRENT_SESSION_ID, 0L)
        val resolvedSessionId = EarSafetyWarningPolicy.resolveSessionId(
            storedSessionId = storedSessionId,
            activeDatabaseSessionId = activeDatabaseSessionId,
            currentState = currentState,
            updatedState = updatedState,
            now = now,
            breakGapMs = breakGapMs
        )
        if (resolvedSessionId != storedSessionId) {
            preferences.edit().putLong(KEY_CURRENT_SESSION_ID, resolvedSessionId).apply()
        }
        return resolvedSessionId
    }

    @Synchronized
    fun wasFirstWarningDelivered(context: Context, sessionId: Long): Boolean {
        if (sessionId <= 0L) return false
        val preferences = context.applicationContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        return preferences.getLong(KEY_WARNED_SESSION_ID, 0L) == sessionId
    }

    @Synchronized
    fun markFirstWarningDelivered(
        context: Context,
        sessionId: Long,
        accumulatedListeningMs: Long,
        thresholdMs: Long
    ): Boolean {
        if (sessionId <= 0L) return false
        val preferences = context.applicationContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        val warnedSessionId = preferences.getLong(KEY_WARNED_SESSION_ID, 0L)
        if (!EarSafetyWarningPolicy.shouldEmitFirstWarning(
                accumulatedListeningMs = accumulatedListeningMs,
                thresholdMs = thresholdMs,
                sessionId = sessionId,
                warnedSessionId = warnedSessionId
            )
        ) return false
        return preferences.edit().putLong(KEY_WARNED_SESSION_ID, sessionId).commit()
    }
}

/**
 * Pure warning/session rules. Threshold checks consume the timer's accumulated
 * value; they never calculate or modify listening duration themselves.
 */
object EarSafetyWarningPolicy {
    fun resolveSessionId(
        storedSessionId: Long,
        activeDatabaseSessionId: Long,
        currentState: EarSafetyTimerState,
        updatedState: EarSafetyTimerState,
        now: Long,
        breakGapMs: Long
    ): Long {
        val inactiveDuration = if (currentState.inactiveSince > 0L) {
            (now - currentState.inactiveSince).coerceAtLeast(0L)
        } else {
            0L
        }
        val newListeningPeriod = storedSessionId <= 0L ||
            currentState == EarSafetyTimerState() ||
            (!currentState.wasActive && updatedState.wasActive &&
                updatedState.accumulatedListeningMs == 0L &&
                (currentState.inactiveSince <= 0L ||
                    inactiveDuration >= breakGapMs.coerceAtLeast(1L)))
        return if (newListeningPeriod) activeDatabaseSessionId else storedSessionId
    }

    fun shouldEmitFirstWarning(
        accumulatedListeningMs: Long,
        thresholdMs: Long,
        sessionId: Long,
        warnedSessionId: Long
    ): Boolean = sessionId > 0L &&
        accumulatedListeningMs >= thresholdMs &&
        warnedSessionId != sessionId
}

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
            // A fully reset state represents a completed break. Keep its inactive
            // marker clear until a new listening period actually starts.
            if (state == EarSafetyTimerState()) {
                return state
            }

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
            if (gapSinceLastActive <= MAX_ACTIVE_SAMPLE_GAP_MS) {
                accumulated += gapSinceLastActive
            }
            // Longer missed samples are not counted, but an active session
            // does not constitute a disconnect or complete break.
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
