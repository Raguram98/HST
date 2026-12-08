package com.starboy.audiopulse.service

import com.starboy.audiopulse.data.ConnectionType
import java.util.Locale

/** Pure wired-handoff decisions, independent of Android and Room for JVM tests. */
data class OpenSessionSnapshot(val id: Long, val connectionType: ConnectionType, val deviceAddress: String)

data class WiredPlugDecision(
    val bluetoothSessionIdsToClose: List<Long> = emptyList(),
    val existingWiredSessionId: Long?,
    val shouldCreateWiredSession: Boolean,
    val skipReason: String? = null
)

data class BluetoothDisconnectDecision(
    val bluetoothSessionIdsToClose: List<Long>,
    val shouldCreateWiredSession: Boolean
)

object WiredHandoffPolicy {
    fun onWiredPlug(
        openSessions: List<OpenSessionSnapshot>,
        wiredAddress: String
    ): WiredPlugDecision {
        val stableAddress = normalize(wiredAddress)
        val bluetoothSessionActive = openSessions.any {
            it.connectionType == ConnectionType.BLUETOOTH
        }
        val existingWired = openSessions.firstOrNull {
            it.connectionType == ConnectionType.WIRED && normalize(it.deviceAddress) == stableAddress
        }

        return when {
            bluetoothSessionActive -> WiredPlugDecision(
                existingWiredSessionId = existingWired?.id,
                shouldCreateWiredSession = false,
                skipReason = "bluetooth_session_active"
            )
            existingWired != null -> WiredPlugDecision(
                existingWiredSessionId = existingWired.id,
                shouldCreateWiredSession = false
            )
            else -> WiredPlugDecision(
                existingWiredSessionId = null,
                shouldCreateWiredSession = true
            )
        }
    }

    fun shouldSkipWiredAudioAdded(openSessions: List<OpenSessionSnapshot>): Boolean =
        openSessions.any { it.connectionType == ConnectionType.BLUETOOTH }

    fun shouldDeferBluetoothAudioRemoval(
        connectionType: ConnectionType,
        reason: String,
        wiredOutputConnected: Boolean,
        matchingBluetoothSessionExists: Boolean
    ): Boolean = connectionType == ConnectionType.BLUETOOTH &&
        reason == "audio_device_removed" && wiredOutputConnected && matchingBluetoothSessionExists

    fun onBluetoothDisconnect(
        openSessions: List<OpenSessionSnapshot>,
        bluetoothAddress: String,
        wiredAddress: String,
        wiredOutputConnected: Boolean
    ): BluetoothDisconnectDecision {
        val stableBluetoothAddress = normalize(bluetoothAddress)
        val stableWiredAddress = normalize(wiredAddress)
        val bluetoothSessionIds = openSessions.filter {
            it.connectionType == ConnectionType.BLUETOOTH &&
                normalize(it.deviceAddress) == stableBluetoothAddress
        }.map { it.id }
        val wiredSessionAlreadyOpen = openSessions.any {
            it.connectionType == ConnectionType.WIRED &&
                normalize(it.deviceAddress) == stableWiredAddress
        }
        return BluetoothDisconnectDecision(
            bluetoothSessionIdsToClose = bluetoothSessionIds,
            shouldCreateWiredSession = bluetoothSessionIds.isNotEmpty() &&
                wiredOutputConnected && !wiredSessionAlreadyOpen
        )
    }

    fun wiredSessionIdsToCloseOnUnplug(
        openSessions: List<OpenSessionSnapshot>,
        wiredAddress: String
    ): List<Long> {
        val stableAddress = normalize(wiredAddress)
        return openSessions.filter {
            it.connectionType == ConnectionType.WIRED && normalize(it.deviceAddress) == stableAddress
        }.map { it.id }
    }

    private fun normalize(address: String): String = address.trim().uppercase(Locale.US)
}
