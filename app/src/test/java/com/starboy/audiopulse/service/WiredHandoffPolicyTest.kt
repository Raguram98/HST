package com.starboy.audiopulse.service

import com.starboy.audiopulse.data.ConnectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WiredHandoffPolicyTest {
    @Test
    fun wiredPlugWhileBluetoothOpen_doesNotCloseBluetoothOrCreateWired() {
        val bluetooth = OpenSessionSnapshot(93L, ConnectionType.BLUETOOTH, "AA:BB:CC:DD:EE:FF")
        val decision = WiredHandoffPolicy.onWiredPlug(
            listOf(bluetooth),
            WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
        )

        assertTrue(decision.bluetoothSessionIdsToClose.isEmpty())
        assertFalse(decision.shouldCreateWiredSession)
        assertEquals("bluetooth_session_active", decision.skipReason)
    }

    @Test
    fun wiredPlugWithoutBluetoothSession_createsWiredSession() {
        val decision = WiredHandoffPolicy.onWiredPlug(
            emptyList(),
            WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
        )

        assertTrue(decision.bluetoothSessionIdsToClose.isEmpty())
        assertTrue(decision.shouldCreateWiredSession)
        assertEquals(null, decision.skipReason)
    }

    @Test
    fun wiredAudioAddedCallbackWhileBluetoothOpen_doesNotCreateWiredSession() {
        val openSessions = listOf(
            OpenSessionSnapshot(93L, ConnectionType.BLUETOOTH, "AA:BB:CC:DD:EE:FF")
        )

        assertTrue(WiredHandoffPolicy.shouldSkipWiredAudioAdded(openSessions))
        assertFalse(WiredHandoffPolicy.shouldSkipWiredAudioAdded(emptyList()))
    }

    @Test
    fun wiredUnplugWithBluetoothOpen_keepsBluetoothOpenAndCreatesNothing() {
        val openSessions = listOf(
            OpenSessionSnapshot(93L, ConnectionType.BLUETOOTH, "AA:BB:CC:DD:EE:FF")
        )

        val closeIds = WiredHandoffPolicy.wiredSessionIdsToCloseOnUnplug(
            openSessions,
            WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
        )

        assertTrue(closeIds.isEmpty())
        assertEquals(93L, openSessions.single().id)
        assertEquals(ConnectionType.BLUETOOTH, openSessions.single().connectionType)
    }

    @Test
    fun wiredUnplugWithWiredSessionOpen_closesOnlyWiredSession() {
        val closeIds = WiredHandoffPolicy.wiredSessionIdsToCloseOnUnplug(
            listOf(
                OpenSessionSnapshot(93L, ConnectionType.BLUETOOTH, "AA:BB:CC:DD:EE:FF"),
                OpenSessionSnapshot(94L, ConnectionType.WIRED, "WIRED:HEADSET")
            ),
            WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
        )

        assertEquals(listOf(94L), closeIds)
    }

    @Test
    fun genuineBluetoothDisconnectWhileWiredConnected_closesBluetoothByAddressAndCreatesWired() {
        val decision = WiredHandoffPolicy.onBluetoothDisconnect(
            openSessions = listOf(
                OpenSessionSnapshot(93L, ConnectionType.BLUETOOTH, "aa:bb:cc:dd:ee:ff")
            ),
            bluetoothAddress = "AA:BB:CC:DD:EE:FF",
            wiredAddress = WiredDeviceIdentity.WIRED_DEVICE_ADDRESS,
            wiredOutputConnected = true
        )

        assertEquals(listOf(93L), decision.bluetoothSessionIdsToClose)
        assertTrue(decision.shouldCreateWiredSession)
    }

    @Test
    fun bluetoothAudioRemovalDuringWiredPlayback_isDeferred() {
        assertTrue(
            WiredHandoffPolicy.shouldDeferBluetoothAudioRemoval(
                connectionType = ConnectionType.BLUETOOTH,
                reason = "audio_device_removed",
                wiredOutputConnected = true,
                matchingBluetoothSessionExists = true
            )
        )
        assertFalse(
            WiredHandoffPolicy.shouldDeferBluetoothAudioRemoval(
                connectionType = ConnectionType.BLUETOOTH,
                reason = "audio_device_removed",
                wiredOutputConnected = false,
                matchingBluetoothSessionExists = true
            )
        )
    }
}
