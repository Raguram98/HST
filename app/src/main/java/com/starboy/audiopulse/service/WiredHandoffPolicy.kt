package com.starboy.audiopulse.service

import com.starboy.audiopulse.data.ConnectionType
import java.util.Locale

/** Pure wired-handoff decisions, independent of Android and Room for JVM tests. */
data class OpenSessionSnapshot(val id: Long, val connectionType: ConnectionType, val deviceAddress: String)

data class WiredPlugDecision(
    val bluetoothSessionIdsToClose: List<Long>,
    val existingWiredSessionId: Long?,
    val shouldCreateWiredSession: Boolean,
    val closeTime: Long
)

object WiredHandoffPolicy {
    fun onWiredPlug(
        openSessions: List<OpenSessionSnapshot>,
        wiredAddress: String,
        eventTimestamp: Long
    ): WiredPlugDecision {
        val stableAddress = normalize(wiredAddress)
        val existingWired = openSessions.firstOrNull {
            it.connectionType == ConnectionType.WIRED && normalize(it.deviceAddress) == stableAddress
        }
        return WiredPlugDecision(
            bluetoothSessionIdsToClose = openSessions
                .filter { it.connectionType == ConnectionType.BLUETOOTH }
                .map { it.id },
            existingWiredSessionId = existingWired?.id,
            shouldCreateWiredSession = existingWired == null,
            closeTime = eventTimestamp
        )
    }

    fun shouldSkipAudioRemoval(
        connectionType: ConnectionType,
        reason: String,
        handoffAlreadyClosed: Boolean
    ): Boolean = connectionType == ConnectionType.BLUETOOTH &&
        reason == "audio_device_removed" && handoffAlreadyClosed

    fun shouldCreateBluetoothAfterUnplug(
        wiredSessionClosed: Boolean,
        bluetoothStillConnected: Boolean,
        bluetoothSessionAlreadyOpen: Boolean
    ): Boolean = wiredSessionClosed && bluetoothStillConnected && !bluetoothSessionAlreadyOpen

    private fun normalize(address: String): String = address.trim().uppercase(Locale.US)
}
