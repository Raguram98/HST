package com.starboy.audiopulse.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.starboy.audiopulse.R
import com.starboy.audiopulse.data.EarSafetyPreferences
import com.starboy.audiopulse.data.EarSafetySettings
import java.util.Locale

class SettingsActivity : AppCompatActivity() {
    private companion object {
        const val NOTIFICATION_PERMISSION_REQUEST = 201
    }

    private lateinit var preferences: EarSafetyPreferences
    private lateinit var container: LinearLayout
    private lateinit var savedSettings: EarSafetySettings
    private lateinit var pendingSettings: EarSafetySettings
    private lateinit var saveButton: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        preferences = EarSafetyPreferences(this)
        container = findViewById(R.id.settings_container)
        findViewById<View>(R.id.settings_back).setOnClickListener { finish() }
        savedSettings = preferences.readAll()
        pendingSettings = savedSettings
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })
        buildSettingsPage()
    }

    private fun buildSettingsPage() {
        addText("Ear Safety", 26f, true, 0)
        addText("Choose how listening reminders and warnings should be configured.", 14f, false, 8)

        addSection("Listening")
        addSwitch("Listening warning", "Enable the first listening-duration warning.", pendingSettings.listeningWarningEnabled) {
            updatePending { copy(listeningWarningEnabled = it) }
        }
        addSlider("First warning", "Time before the first listening warning.", 1, 180, 1,
            pendingSettings.firstWarningMinutes, " min") {
            updatePending { copy(firstWarningMinutes = it) }
        }
        addSlider("Break gap", "A pause of this duration with no active headphone session resets the listening timer. This is separate from break reminders.",
            1, 30, 1, pendingSettings.breakGapMinutes, " min") {
            updatePending { copy(breakGapMinutes = it) }
        }

        addSection("Volume")
        addSwitch("Volume warning", "Enable a warning when the configured volume threshold is exceeded.", pendingSettings.volumeWarningEnabled) {
            updatePending { copy(volumeWarningEnabled = it) }
        }
        addSlider("Volume threshold", "Configured warning threshold.", 50, 100, 5,
            pendingSettings.volumeThresholdPercent, "%") {
            updatePending { copy(volumeThresholdPercent = it) }
        }
        addSpinner("Warning frequency", "How often the volume warning should be configured to appear.",
            listOf(EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION,
                EarSafetyPreferences.FREQUENCY_EVERY_TIME, EarSafetyPreferences.FREQUENCY_OFF),
            pendingSettings.volumeWarningFrequency) {
            updatePending { copy(volumeWarningFrequency = it) }
        }

        addSection("Break reminders")
        addSwitch("Break reminders", "Enable recurring break reminder preferences.", pendingSettings.breakRemindersEnabled) {
            updatePending { copy(breakRemindersEnabled = it) }
        }
        addSlider("Reminder interval", "Time between configured break reminders after the first warning.",
            5, 60, 5, pendingSettings.breakReminderIntervalMinutes, " min") {
            updatePending { copy(breakReminderIntervalMinutes = it) }
        }

        addSection("Quiet hours")
        addSwitch("Quiet hours", "Configure a period when alerts should be kept quiet.", pendingSettings.quietHoursEnabled) {
            updatePending { copy(quietHoursEnabled = it) }
        }
        addTimePicker("Start", pendingSettings.quietHoursStartMinutes) {
            updatePending { copy(quietHoursStartMinutes = it) }
        }
        addTimePicker("End", pendingSettings.quietHoursEndMinutes) {
            updatePending { copy(quietHoursEndMinutes = it) }
        }

        addSection("Delivery")
        addSwitch("Notifications", "Allow alert delivery through notifications.", pendingSettings.notificationDeliveryEnabled) {
            updatePending { copy(notificationDeliveryEnabled = it) }
            if (it && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    NOTIFICATION_PERMISSION_REQUEST
                )
            }
        }
        addSwitch("In-app banner", "Allow alert delivery through an in-app banner.", pendingSettings.inAppBannerEnabled) {
            updatePending { copy(inAppBannerEnabled = it) }
        }

        saveButton = MaterialButton(this).apply {
            text = "Save"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { saveSettings() }
        }
        container.addView(saveButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(24) })
    }

    private fun updatePending(update: EarSafetySettings.() -> EarSafetySettings) {
        pendingSettings = pendingSettings.update()
        saveButton.isEnabled = pendingSettings != savedSettings
    }

    private fun saveSettings() {
        preferences.saveAll(pendingSettings)
        savedSettings = preferences.readAll()
        pendingSettings = savedSettings
        saveButton.isEnabled = false
        Snackbar.make(container, "Settings saved", Snackbar.LENGTH_SHORT).show()
    }

    private fun addSection(title: String) {
        addText(title, 18f, true, 28)
        val divider = View(this).apply {
            setBackgroundColor(getColor(R.color.md_theme_outline))
        }
        container.addView(divider, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
        ).apply {
            topMargin = dp(10)
            bottomMargin = dp(12)
        })
    }

    private fun addSwitch(title: String, description: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
        val control = MaterialSwitch(this).apply {
            text = title
            textSize = 16f
            setTextColor(getColor(R.color.md_theme_on_surface))
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
        }
        container.addView(control, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        addText(description, 12f, false, 2)
    }

    private fun addSlider(
        title: String, description: String, min: Int, max: Int, step: Int,
        initialValue: Int, suffix: String, onChanged: (Int) -> Unit
    ) {
        val labelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        labelRow.addView(makeText(title, 14f, true), LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))
        val valueView = makeText("$initialValue$suffix", 14f, true)
        labelRow.addView(valueView)
        container.addView(labelRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(16) })
        addText(description, 12f, false, 3)

        val seekBar = SeekBar(this)
        seekBar.max = (max - min) / step
        seekBar.progress = (initialValue.coerceIn(min, max) - min) / step
        container.addView(seekBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = min + progress * step
                valueView.text = "$value$suffix"
                if (fromUser) onChanged(value)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
    }

    private fun addSpinner(
        title: String, description: String, options: List<String>,
        selectedValue: String, onChanged: (String) -> Unit
    ) {
        addText(title, 14f, true, 16)
        addText(description, 12f, false, 3)
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity,
                android.R.layout.simple_spinner_item, options).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection(options.indexOf(selectedValue).coerceAtLeast(0))
        }
        container.addView(spinner, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })

        var currentSelection = selectedValue
        spinner.onItemSelectedListener = SimpleItemSelectedListener { position ->
            val selected = options[position]
            if (selected != currentSelection) {
                currentSelection = selected
                onChanged(selected)
            }
        }
    }

    private fun addTimePicker(title: String, initialMinutes: Int, onChanged: (Int) -> Unit) {
        addText(title, 14f, true, 14)
        val timeButton = MaterialButton(this)
        timeButton.isAllCaps = false
        timeButton.text = formatTime(initialMinutes)
        timeButton.setOnClickListener {
            val currentMinutes = if (title == "Start") {
                pendingSettings.quietHoursStartMinutes
            } else {
                pendingSettings.quietHoursEndMinutes
            }
            TimePickerDialog(this@SettingsActivity, { _, hour, minute ->
                val minutes = hour * 60 + minute
                onChanged(minutes)
                timeButton.text = formatTime(minutes)
            }, currentMinutes / 60, currentMinutes % 60, true).show()
        }
        container.addView(timeButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })
    }

    private fun formatTime(minutes: Int): String {
        return String.format(Locale.getDefault(), "%02d:%02d", minutes / 60, minutes % 60)
    }

    private fun addText(value: String, size: Float, bold: Boolean, topMargin: Int) {
        val textView = makeText(value, size, bold)
        container.addView(textView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { this.topMargin = dp(topMargin) })
    }

    private fun makeText(value: String, size: Float, bold: Boolean): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(getColor(if (bold) R.color.md_theme_on_surface
                else R.color.md_theme_on_surface_variant))
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
