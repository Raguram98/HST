package com.starboy.audiopulse.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.starboy.audiopulse.R
import com.starboy.audiopulse.data.EarSafetyPreferences
import com.starboy.audiopulse.service.DiagnosticLogger
import com.starboy.audiopulse.service.EarSafetyWarningEventBus
import com.starboy.audiopulse.service.VolumeWarningEventBus
import com.starboy.audiopulse.service.HeadphoneTrackingService

/**
 * Main activity with bottom navigation between List and Dashboard views.
 * Tab fragments are kept in the FragmentManager so switching tabs does not
 * recreate their views or reset their scroll positions.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var bottomNav: BottomNavigationView
    private var permissionRequestInProgress = false
    private var warningEventUnsubscribe: (() -> Unit)? = null
    private var volumeWarningEventUnsubscribe: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep diagnostic history across launches; the logger retains the latest 500 entries.
        DiagnosticLogger.log(
            context = this,
            source = "main_activity",
            event = "APP_LIFECYCLE",
            deviceName = "N/A",
            deviceType = "APP",
            details = "callback=onCreate"
        )
        setContentView(R.layout.activity_main)
        checkBluetoothPermissions()

        bottomNav = findViewById(R.id.bottom_navigation)
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_list, R.id.nav_dashboard -> {
                    showTab(item.itemId)
                    true
                }
                else -> false
            }
        }
        // Tapping the already-selected tab should leave its current position alone.
        bottomNav.setOnItemReselectedListener { }

        val selectedTab = savedInstanceState?.getInt(SELECTED_TAB_KEY) ?: R.id.nav_list
        bottomNav.selectedItemId = selectedTab
        showTab(selectedTab)
    }

    private fun showTab(itemId: Int) {
        val fragmentManager = supportFragmentManager
        val targetTag = when (itemId) {
            R.id.nav_dashboard -> DASHBOARD_TAG
            else -> SESSION_LIST_TAG
        }

        val targetFragment = fragmentManager.findFragmentByTag(targetTag)
            ?: if (itemId == R.id.nav_dashboard) {
                DashboardFragment()
            } else {
                SessionListFragment()
            }

        val transaction = fragmentManager.beginTransaction()
        val sessionList = fragmentManager.findFragmentByTag(SESSION_LIST_TAG)
        val dashboard = fragmentManager.findFragmentByTag(DASHBOARD_TAG)

        if (sessionList != null && sessionList != targetFragment) {
            transaction.hide(sessionList)
        }
        if (dashboard != null && dashboard != targetFragment) {
            transaction.hide(dashboard)
        }

        if (targetFragment.isAdded) {
            transaction.show(targetFragment)
        } else {
            transaction.add(R.id.fragment_container, targetFragment, targetTag)
        }

        transaction.commit()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(SELECTED_TAB_KEY, bottomNav.selectedItemId)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        DiagnosticLogger.log(
            context = this,
            source = "main_activity",
            event = "APP_LIFECYCLE",
            deviceName = "N/A",
            deviceType = "APP",
            details = "callback=onStart"
        )
        // Start only while the activity is visible. The service then remains
        // independent of this activity's onStop()/onDestroy() callbacks.
        startTrackingServiceIfPermitted()
        warningEventUnsubscribe = EarSafetyWarningEventBus.subscribe { event ->
            runOnUiThread {
                if (EarSafetyPreferences(this).inAppBannerEnabled) {
                    val minutes = event.accumulatedListeningMs / 60_000L
                    Snackbar.make(
                        findViewById(android.R.id.content),
                        "Listening for about $minutes minutes. Consider taking a break.",
                        Snackbar.LENGTH_LONG
                    ).setAction("Dismiss") { }.show()
                }
            }
        }
        volumeWarningEventUnsubscribe = VolumeWarningEventBus.subscribe { event ->
            runOnUiThread {
                if (EarSafetyPreferences(this).inAppBannerEnabled) {
                    Snackbar.make(
                        findViewById(android.R.id.content),
                        "Media volume is at ${event.currentVolumePercent}%. Your configured " +
                            "warning threshold is ${event.thresholdPercent}%.",
                        Snackbar.LENGTH_LONG
                    ).setAction("Dismiss") { }.show()
                }
            }
        }
    }

    override fun onStop() {
        DiagnosticLogger.log(
            context = this,
            source = "main_activity",
            event = "APP_LIFECYCLE",
            deviceName = "N/A",
            deviceType = "APP",
            details = "callback=onStop"
        )
        warningEventUnsubscribe?.invoke()
        warningEventUnsubscribe = null
        volumeWarningEventUnsubscribe?.invoke()
        volumeWarningEventUnsubscribe = null
        super.onStop()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == TRACKING_PERMISSION_REQUEST) {
            permissionRequestInProgress = false
            if (getMissingTrackingPermissions().isEmpty()) {
                startTrackingServiceIfPermitted()
            }
        }
    }

    private fun checkBluetoothPermissions() {
        val missingPermissions = getMissingTrackingPermissions()
        if (missingPermissions.isNotEmpty() && !permissionRequestInProgress) {
            permissionRequestInProgress = true
            ActivityCompat.requestPermissions(
                this,
                missingPermissions,
                TRACKING_PERMISSION_REQUEST
            )
        }
    }

    private fun startTrackingServiceIfPermitted() {
        if (getMissingTrackingPermissions().isNotEmpty()) {
            checkBluetoothPermissions()
            return
        }

        val serviceIntent = Intent(this, HeadphoneTrackingService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)
    }

    private fun getMissingTrackingPermissions(): Array<String> {
        val requiredPermissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requiredPermissions.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        return requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()
    }

    companion object {
        private const val TRACKING_PERMISSION_REQUEST = 100
        private const val SELECTED_TAB_KEY = "selected_bottom_tab"
        private const val SESSION_LIST_TAG = "session_list_tab"
        private const val DASHBOARD_TAG = "dashboard_tab"
    }
}
