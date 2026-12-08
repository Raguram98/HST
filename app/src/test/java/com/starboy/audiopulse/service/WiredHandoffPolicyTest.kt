package com.starboy.audiopulse.service

import com.starboy.audiopulse.data.ConnectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WiredHandoffPolicyTest {
    @Test
    fun wiredPlugWhileBluetoothOpen_skipsWithoutClosingOrCreatingWired() {
        val decision = WiredHandoffPolicy.onWiredPlug(
            listOf(OpenSessionSnapshot(93L, ConnectionType.BLUETOOTH, "AA:BB:CC:DD:EE:FF")),
            "wired:headset"
        )

        assertEquals(null, decision.existingWiredSessionId)
        assertFalse(decision.shouldCreateWiredSession)
        assertEquals("bluetooth_session_active", decision.skipReason)
    }

    @Test
    fun wiredPlugWithoutBluetoothSession_createsOnlyWiredSession() {
        val decision = WiredHandoffPolicy.onWiredPlug(
            emptyList(),
            "wired:headset",
        )

        assertTrue(decision.bluetoothSessionIdsToClose.isEmpty())
        assertTrue(decision.shouldCreateWiredSession)
    }

    @Test
    fun secondWiredAddedCallback_reusesExistingWiredSession() {
        val decision = WiredHandoffPolicy.onWiredPlug(
            listOf(OpenSessionSnapshot(94L, ConnectionType.WIRED, "WIRED:HEADSET")),
            "wired:headset",
        )

        assertEquals(94L, decision.existingWiredSessionId)
        assertFalse(decision.shouldCreateWiredSession)
        assertTrue(decision.bluetoothSessionIdsToClose.isEmpty())
    }

    @Test
    fun wiredUnplug_closesOnlyMatchingWiredSessionAndNeverCreatesBluetooth() {
        val closeIds = WiredHandoffPolicy.wiredSessionIdsToCloseOnUnplug(
            listOf(
                OpenSessionSnapshot(93L, ConnectionType.BLUETOOTH, "AA:BB:CC:DD:EE:FF"),
                OpenSessionSnapshot(94L, ConnectionType.WIRED, "WIRED:HEADSET")
            ),
            "wired:headset"
        )

        assertEquals(listOf(94L), closeIds)
        assertFalse(closeIds.contains(93L))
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
