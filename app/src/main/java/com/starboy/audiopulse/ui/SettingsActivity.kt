package com.starboy.audiopulse.ui

import android.app.TimePickerDialog
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.materialswitch.MaterialSwitch
import com.starboy.audiopulse.R
import com.starboy.audiopulse.data.EarSafetyPreferences
import java.util.Locale

class SettingsActivity : AppCompatActivity() {
    private lateinit var preferences: EarSafetyPreferences
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        preferences = EarSafetyPreferences(this)
        container = findViewById(R.id.settings_container)
        buildSettingsPage()
    }

    private fun buildSettingsPage() {
        addText("Ear Safety", 26f, true, 0)
        addText("Choose how listening reminders and warnings should be configured.", 14f, false, 8)

        addSection("Listening")
        addSwitch("Listening warning", "Enable the first listening-duration warning.", preferences.listeningWarningEnabled) {
            preferences.listeningWarningEnabled = it
        }
        addSlider("First warning", "Time before the first listening warning.", 15, 180, 15,
            preferences.firstWarningMinutes, " min") { preferences.firstWarningMinutes = it }
        addSlider("Break gap", "A pause of this duration with no active headphone session resets the listening timer. This is separate from break reminders.",
            1, 30, 1, preferences.breakGapMinutes, " min") { preferences.breakGapMinutes = it }

        addSection("Volume")
        addSwitch("Volume warning", "Enable a warning when the configured volume threshold is exceeded.", preferences.volumeWarningEnabled) {
            preferences.volumeWarningEnabled = it
        }
        addSlider("Volume threshold", "Configured warning threshold.", 50, 100, 5,
            preferences.volumeThresholdPercent, "%") { preferences.volumeThresholdPercent = it }
        addSpinner("Warning frequency", "How often the volume warning should be configured to appear.",
            listOf(EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION,
                EarSafetyPreferences.FREQUENCY_EVERY_TIME, EarSafetyPreferences.FREQUENCY_OFF),
            preferences.volumeWarningFrequency) { preferences.volumeWarningFrequency = it }

        addSection("Break reminders")
        addSwitch("Break reminders", "Enable recurring break reminder preferences.", preferences.breakRemindersEnabled) {
            preferences.breakRemindersEnabled = it
        }
        addSlider("Reminder interval", "Time between configured break reminders after the first warning.",
            5, 60, 5, preferences.breakReminderIntervalMinutes, " min") {
            preferences.breakReminderIntervalMinutes = it
        }

        addSection("Quiet hours")
        addSwitch("Quiet hours", "Configure a period when alerts should be kept quiet.", preferences.quietHoursEnabled) {
            preferences.quietHoursEnabled = it
        }
        addTimePicker("Start", preferences.quietHoursStartMinutes) {
            preferences.quietHoursStartMinutes = it
        }
        addTimePicker("End", preferences.quietHoursEndMinutes) {
            preferences.quietHoursEndMinutes = it
        }

        addSection("Delivery")
        addSwitch("Notifications", "Allow alert delivery through notifications.", preferences.notificationDeliveryEnabled) {
            preferences.notificationDeliveryEnabled = it
        }
        addSwitch("In-app banner", "Allow alert delivery through an in-app banner.", preferences.inAppBannerEnabled) {
            preferences.inAppBannerEnabled = it
        }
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

        var ignoreInitialSelection = true
        spinner.onItemSelectedListener = SimpleItemSelectedListener { position ->
            if (ignoreInitialSelection) ignoreInitialSelection = false
            else onChanged(options[position])
        }
    }

    private fun addTimePicker(title: String, initialMinutes: Int, onChanged: (Int) -> Unit) {
        addText(title, 14f, true, 14)
        val timeButton = com.google.android.material.button.MaterialButton(this)
        timeButton.isAllCaps = false
        timeButton.text = formatTime(initialMinutes)
        timeButton.setOnClickListener {
            val currentMinutes = if (title == "Start") {
                preferences.quietHoursStartMinutes
            } else {
                preferences.quietHoursEndMinutes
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
