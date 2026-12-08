package com.starboy.audiopulse.service

import java.util.Locale

/** Canonical identity and display-name rules for wired audio outputs. */
object WiredDeviceIdentity {
    const val WIRED_DEVICE_ADDRESS = "wired:headset"

    fun normalizeStoredAddress(address: String): String =
        if (address.equals(WIRED_DEVICE_ADDRESS, ignoreCase = true)) {
            WIRED_DEVICE_ADDRESS
        } else {
            address.trim()
        }

    fun addressesMatch(first: String, second: String): Boolean =
        first.trim().equals(second.trim(), ignoreCase = true)
}

object WiredDeviceName {
    const val DEFAULT_DISPLAY_NAME = "Wired headphones"

    fun resolve(productName: String?, model: String, manufacturer: String): String {
        val candidate = productName?.trim().orEmpty()
        if (candidate.isBlank()) return DEFAULT_DISPLAY_NAME

        val sameAsModel = model.isNotBlank() && candidate.equals(model.trim(), ignoreCase = true)
        val sameAsManufacturer = manufacturer.isNotBlank() &&
            candidate.equals(manufacturer.trim(), ignoreCase = true)
        val startsWithModel = model.isNotBlank() &&
            candidate.startsWith(model.trim(), ignoreCase = true)

        return if (sameAsModel || sameAsManufacturer || startsWithModel) {
            DEFAULT_DISPLAY_NAME
        } else {
            candidate
        }
    }
}
