package com.starboy.audiopulse.service

/**
 * Pure recovery decision rules so restart reconciliation can be unit tested
 * without Android services, Room, or a physical Bluetooth device.
 */
enum class SessionRecoveryAction {
    NO_OPEN_SESSION,
    KEEP_OPEN,
    CLOSE_ABSENT,
    CLOSE_GAP,
    CLOSE_LEGACY
}

data class SessionRecoveryDecision(
    val action: SessionRecoveryAction,
    val closeAt: Long? = null,
    val reason: String,
    val createReplacement: Boolean = false
)

object SessionRecoveryPolicy {
    const val RECONNECT_GAP_MS = 45_000L

    fun decide(
        hasOpenSession: Boolean,
        deviceConnected: Boolean,
        lastSeenAt: Long?,
        sessionStart: Long,
        now: Long
    ): SessionRecoveryDecision {
        if (!hasOpenSession) {
            return SessionRecoveryDecision(
                SessionRecoveryAction.NO_OPEN_SESSION,
                reason = "no_open_session"
            )
        }

        if (lastSeenAt == null) {
            return SessionRecoveryDecision(
                action = SessionRecoveryAction.CLOSE_LEGACY,
                closeAt = sessionStart,
                reason = "closed_at_session_start_legacy_last_seen_missing",
                createReplacement = deviceConnected
            )
        }

        if (!deviceConnected) {
            return SessionRecoveryDecision(
                action = SessionRecoveryAction.CLOSE_ABSENT,
                closeAt = lastSeenAt,
                reason = "closed_at_last_seen_device_absent"
            )
        }

        if (now - lastSeenAt > RECONNECT_GAP_MS) {
            return SessionRecoveryDecision(
                action = SessionRecoveryAction.CLOSE_GAP,
                closeAt = lastSeenAt,
                reason = "closed_at_last_seen_gap",
                createReplacement = true
            )
        }

        return SessionRecoveryDecision(
            action = SessionRecoveryAction.KEEP_OPEN,
            reason = "device_still_connected"
        )
    }
}
