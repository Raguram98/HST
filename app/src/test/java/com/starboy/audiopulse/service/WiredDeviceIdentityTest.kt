package com.starboy.audiopulse.service

import com.starboy.audiopulse.data.ConnectionType
import com.starboy.audiopulse.data.HeadphoneSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WiredDeviceIdentityTest {
    @Test
    fun phoneModelProductName_usesWiredFallback() {
        assertEquals(
            "Wired headphones",
            WiredDeviceName.resolve("RMX3867", "RMX3867", "realme")
        )
    }

    @Test
    fun blankProductName_usesWiredFallback() {
        assertEquals(
            "Wired headphones",
            WiredDeviceName.resolve("  ", "RMX3867", "realme")
        )
    }

    @Test
    fun realHeadphoneProductName_isPreserved() {
        assertEquals(
            "Sony WH-1000XM4",
            WiredDeviceName.resolve("Sony WH-1000XM4", "RMX3867", "realme")
        )
    }

    @Test
    fun wiredAddresses_matchRegardlessOfCase() {
        assertTrue(
            WiredDeviceIdentity.addressesMatch("WIRED:HEADSET", "wired:headset")
        )
        assertEquals(
            WiredDeviceIdentity.WIRED_DEVICE_ADDRESS,
            WiredDeviceIdentity.normalizeStoredAddress("WIRED:HEADSET")
        )
    }

    @Test
    fun lookupFindsOpenSessionStoredWithLegacyUppercaseAddress() {
        val legacySession = HeadphoneSession(
            id = 116L,
            deviceName = "Wired headphones",
            connectionType = ConnectionType.WIRED,
            deviceAddress = "WIRED:HEADSET",
            connectedTime = 1L,
            disconnectedTime = null,
            isActive = true
        )

        val matchingSessions = listOf(legacySession).filter {
            it.isActive && WiredDeviceIdentity.addressesMatch(
                it.deviceAddress,
                WiredDeviceIdentity.WIRED_DEVICE_ADDRESS
            )
        }

        assertEquals(1, matchingSessions.size)
        assertEquals(116L, matchingSessions.single().id)
    }
}
