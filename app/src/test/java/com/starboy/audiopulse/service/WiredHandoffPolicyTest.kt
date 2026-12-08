package com.starboy.audiopulse.service

import com.starboy.audiopulse.data.ConnectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WiredHandoffPolicyTest {
    @Test
    fun wiredPlug_closesBluetoothAtPlugTimestampBeforeOpeningWired() {
        val plugTime = 21_10_45_447L
        val decision = WiredHandoffPolicy.onWiredPlug(
            listOf(OpenSessionSnapshot(93L, ConnectionType.BLUETOOTH, "AA:BB:CC:DD:EE:FF")),
            "wired:headset",
            plugTime
        )

        assertEquals(listOf(93L), decision.bluetoothSessionIdsToClose)
        assertEquals(plugTime, decision.closeTime)
        assertTrue(decision.shouldCreateWiredSession)
        assertEquals(null, decision.existingWiredSessionId)
    }

    @Test
    fun wiredPlugWithoutBluetoothSession_createsOnlyWiredSession() {
        val decision = WiredHandoffPolicy.onWiredPlug(
            emptyList(),
            "wired:headset",
            100L
        )

        assertTrue(decision.bluetoothSessionIdsToClose.isEmpty())
        assertTrue(decision.shouldCreateWiredSession)
    }

    @Test
    fun secondWiredAddedCallback_reusesExistingWiredSession() {
        val decision = WiredHandoffPolicy.onWiredPlug(
            listOf(OpenSessionSnapshot(94L, ConnectionType.WIRED, "WIRED:HEADSET")),
            "wired:headset",
            200L
        )

        assertEquals(94L, decision.existingWiredSessionId)
        assertFalse(decision.shouldCreateWiredSession)
        assertTrue(decision.bluetoothSessionIdsToClose.isEmpty())
    }

    @Test
    fun wiredUnplugWithBluetoothStillConnected_allowsBluetoothSessionToReturn() {
        assertTrue(
            WiredHandoffPolicy.shouldCreateBluetoothAfterUnplug(
                wiredSessionClosed = true,
                bluetoothStillConnected = true,
                bluetoothSessionAlreadyOpen = false
            )
        )
        assertFalse(
            WiredHandoffPolicy.shouldCreateBluetoothAfterUnplug(
                wiredSessionClosed = true,
                bluetoothStillConnected = true,
                bluetoothSessionAlreadyOpen = true
            )
        )
    }

    @Test
    fun bluetoothAudioRemovalAfterHandoff_isSkippedButRealDisconnectIsNot() {
        assertTrue(
            WiredHandoffPolicy.shouldSkipAudioRemoval(
                ConnectionType.BLUETOOTH,
                "audio_device_removed",
                handoffAlreadyClosed = true
            )
        )
        assertFalse(
            WiredHandoffPolicy.shouldSkipAudioRemoval(
                ConnectionType.BLUETOOTH,
                "audio_device_removed",
                handoffAlreadyClosed = false
            )
        )
        assertFalse(
            WiredHandoffPolicy.shouldSkipAudioRemoval(
                ConnectionType.BLUETOOTH,
                "bluetooth_a2dp_disconnected",
                handoffAlreadyClosed = true
            )
        )
    }
}
