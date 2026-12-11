package com.starboy.audiopulse.ui

import android.content.Context
import android.content.Intent

/** Shared entry point for opening the app's settings page. */
object SettingsNavigation {
    fun open(context: Context) {
        context.startActivity(Intent(context, SettingsActivity::class.java))
    }
}