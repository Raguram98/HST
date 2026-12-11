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
        addText("Ear Safety", 26f, true, topMargin = 0)
        addText(
            "Choose how listening reminders and warnings should be configured.",
            14f,
            false,
            topMargin = 8
        )

        addSection("Listening")
        addSwitch(
            "Listening warning",
            "Enable the first listening-duration warning.",
            preferences.listeningWarningEnabled
        ) { preferences.listeningWarningEnabled = it }
        addSlider(
            title = "First warning",
            description = "Time before the first listening warning.",
            min = 15,
            max = 180,
            step = 15,
            initialValue = preferences.firstWarningMinutes,
            suffix = " min"
        ) { preferences.firstWarningMinutes = it }

        addSlider(
            title = "Break gap",
            description = "A pause of this duration with no active headphone session resets the listening timer. This is separate from break reminders.",
            min = 1,
            max = 30,
            step = 1,
            initialValue = preferences.breakGapMinutes,
            suffix = " min"
        ) { preferences.breakGapMinutes = it }

        addSection("Volume")
        addSwitch(
            "Volume warning",
            "Enable a warning when the configured volume threshold is exceeded.",
            preferences.volumeWarningEnabled
        ) { preferences.volumeWarningEnabled = it }
        addSlider(
            title = "Volume threshold",
            description = "Configured warning threshold.",
            min = 50,
            max = 100,
            step = 5,
            initialValue = preferences.volumeThresholdPercent,
            suffix = "%"
        ) { preferences.volumeThresholdPercent = it }
        addSpinner(
            title = "Warning frequency",
            description = "How often the volume warning should be configured to appear.",
            options = listOf(
                EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION,
                EarSafetyPreferences.FREQUENCY_EVERY_TIME,
                EarSafetyPreferences.FREQUENCY_OFF
            ),
            selectedValue = preferences.volumeWarningFrequency
        ) { preferences.volumeWarningFrequency = it }

        addSection("Break reminders")
        addSwitch(
            "Break reminders",
            "Enable recurring break reminder preferences.",
            preferences.breakRemindersEnabled
        ) { preferences.breakRemindersEnabled = it }
        addSlider(
            title = "Reminder interval",
            description = "Time between configured break reminders after the first warning.",
            min = 5,
            max = 60,
            step = 5,
            initialValue = preferences.breakReminderIntervalMinutes,
            suffix = " min"
        ) { preferences.breakReminderIntervalMinutes = it }

        addSection("Quiet hours")
        addSwitch(
            "Quiet hours",
            "Configure a period when alerts should be kept quiet.",
            preferences.quietHoursEnabled
        ) { preferences.quietHoursEnabled = it }
        addTimePicker(
            title = "Start",
            initialMinutes = preferences.quietHoursStartMinutes
        ) { preferences.quietHoursStartMinutes = it }
        addTimePicker(
            title = "End",
            initialMinutes = preferences.quietHoursEndMinutes
        ) { preferences.quietHoursEndMinutes = it }

        addSection("Delivery")
        addSwitch(
            "Notifications",
            "Allow alert delivery through notifications.",
            preferences.notificationDeliveryEnabled
        ) { preferences.notificationDeliveryEnabled = it }
        addSwitch(
            "In-app banner",
            "Allow alert delivery through an in-app banner.",
            preferences.inAppBannerEnabled
        ) { preferences.inAppBannerEnabled = it }
    }

    private fun addSection(title: String) {
        addText(title, 18f, true, topMargin = 28)
        val divider = View(this).apply {
            setBackgroundColor(getColor(R.color.md_theme_outline))
        }
        container.addView(
            divider,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(12)
            }
        )
    }

    private fun addSwitch(
        title: String,
        description: String,
        checked: Boolean,
        onChanged: (Boolean) -> Unit
    ) {
        val control = MaterialSwitch(this).apply {
            text = title
            textSize = 16f
            setTextColor(getColor(R.color.md_theme_on_surface))
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
        }
        container.addView(
            control,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )
        addText(description, 12f, false, topMargin = 2)
    }

    private fun addSlider(
        title: String,
        description: String,
        min: Int,
        max: Int,
        step: Int,
        initialValue: Int,
        suffix: String,
        onChanged: (Int) -> Unit
    ) {
        val labelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val titleView = makeText(title, 14f, true)
        labelRow.addView(
            titleView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val valueView = makeText("$initialValue$suffix", 14f, true)
        labelRow.addView(valueView)
        container.addView(
            labelRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        )
        addText(description, 12f, false, topMargin = 3)

        val seekBar = SeekBar(this).apply {
            max = (max - min) / step
            progress = ((initialValue.coerceIn(min, max) - min) / step)
        }
        container.addView(
            seekBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        )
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
        title: String,
        description: String,
        options: List<String>,
        selectedValue: String,
        onChanged: (String) -> Unit
    ) {
        addText(title, 14f, true, topMargin = 16)
        addText(description, 12f, false, topMargin = 3)

        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity,
                android.R.layout.simple_spinner_item,
                options
            ).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection(options.indexOf(selectedValue).coerceAtLeast(0))
        }
        container.addView(
            spinner,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        )

        var ignoreInitialSelection = true
        spinner.onItemSelectedListener = SimpleItemSelectedListener { position ->
            if (ignoreInitialSelection) {
                ignoreInitialSelection = false
            } else {
                onChanged(options[position])
            }
        }
    }

    private fun addTimePicker(
        title: String,
        initialMinutes: Int,
        onChanged: (Int) -> Unit
    ) {
        addText(title, 14f, true, topMargin = 14)
        val timeButton = com.google.android.material.button.MaterialButton(this).apply {
            isAllCaps = false
            text = formatTime(initialMinutes)
            setOnClickListener {
                val currentMinutes = if (title == "Start") {
                    preferences.quietHoursStartMinutes
                } else {
                    preferences.quietHoursEndMinutes
                }
                TimePickerDialog(
                    this@SettingsActivity,
                    { _, hour, minute ->
                        val minutes = hour * 60 + minute
                        onChanged(minutes)
                        text = formatTime(minutes)
                    },
                    currentMinutes / 60,
                    currentMinutes % 60,
                    true
                ).show()
            }
        }
        container.addView(
            timeButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        )
    }

    private fun formatTime(minutes: Int): String {
        val hour = minutes / 60
        val minute = minutes % 60
        return String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
    }

    private fun addText(
        value: String,
        size: Float,
        bold: Boolean,
        topMargin: Int
    ) {
        val textView = makeText(value, size, bold)
        container.addView(
            textView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(topMargin) }
        )
    }

    private fun makeText(value: String, size: Float, bold: Boolean): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(
                getColor(
                    if (bold) R.color.md_theme_on_surface
                    else R.color.md_theme_on_surface_variant
                )
            )
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
