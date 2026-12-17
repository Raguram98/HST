package com.starboy.audiopulse.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.starboy.audiopulse.BuildConfig
import com.starboy.audiopulse.R
import com.starboy.audiopulse.service.DiagnosticLogger
import java.text.SimpleDateFormat
import java.util.Locale

class DiagnosticsActivity : AppCompatActivity() {
    private lateinit var entryCount: TextView
    private lateinit var lastEntryLabel: TextView
    private val refreshHandler = Handler(Looper.getMainLooper())

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshDiagnosticInfo()
            refreshHandler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_diagnostics)

        val exportButton = findViewById<Button>(R.id.export_diagnostics_button)
        val copyButton = findViewById<Button>(R.id.copy_diagnostics_button)
        val clearButton = findViewById<Button>(R.id.clear_diagnostics_button)
        entryCount = findViewById(R.id.diagnostics_entry_count)
        lastEntryLabel = findViewById(R.id.diagnostics_last_entry)
        val buildLabel = findViewById<TextView>(R.id.diagnostics_build_label)

        refreshDiagnosticInfo()
        buildLabel.text =
            "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${BuildConfig.GIT_SHA}"

        exportButton.setOnClickListener {
            try {
                val exportFile = DiagnosticLogger.createShareExportFile(this)
                val contentUri = FileProvider.getUriForFile(
                    this,
                    "${BuildConfig.APPLICATION_ID}.fileprovider",
                    exportFile
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    clipData = ClipData.newUri(contentResolver, exportFile.name, contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(shareIntent, "Share diagnostics"))
            } catch (e: Exception) {
                Toast.makeText(this, "Unable to export diagnostics: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        copyButton.setOnClickListener {
            val logs = DiagnosticLogger.getLogs(this)
            if (logs.isBlank()) {
                Toast.makeText(this, "No diagnostic logs to copy", Toast.LENGTH_SHORT).show()
            } else {
                val clipboard = getSystemService(ClipboardManager::class.java)
                clipboard.setPrimaryClip(ClipData.newPlainText("AudioPulse diagnostics", logs))
                Toast.makeText(this, "Diagnostic logs copied", Toast.LENGTH_SHORT).show()
            }
        }

        clearButton.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Clear diagnostics")
                .setMessage("Clear all diagnostic entries? Export first if you need them.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear") { _, _ ->
                    DiagnosticLogger.clear(this)
                    refreshDiagnosticInfo()
                }
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshHandler.removeCallbacks(refreshRunnable)
        refreshRunnable.run()
    }

    override fun onPause() {
        refreshHandler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    private fun refreshDiagnosticInfo() {
        val count = DiagnosticLogger.getEntryCount(this)
        entryCount.text = "$count stored ${if (count == 1) "entry" else "entries"}"

        val timestamp = DiagnosticLogger.getLatestEntryTimestamp(this)
        if (timestamp == null) {
            lastEntryLabel.text = "Last log entry: No entries yet"
            return
        }

        val parsedDate = try {
            SimpleDateFormat(TIMESTAMP_FORMAT, Locale.US).parse(timestamp)
        } catch (e: Exception) {
            null
        }
        lastEntryLabel.text = if (parsedDate == null) {
            "Last log entry: Time unavailable"
        } else {
            "Last log entry: ${formatRelativeTime(System.currentTimeMillis() - parsedDate.time)}"
        }
    }

    private fun formatRelativeTime(ageMillis: Long): String {
        if (ageMillis < 5_000L) return "Just now"
        val ageSeconds = ageMillis.coerceAtLeast(0L) / 1_000L
        return when {
            ageSeconds < 60L -> "$ageSeconds seconds ago"
            ageSeconds < 3_600L -> "${ageSeconds / 60L} minutes ago"
            ageSeconds < 86_400L -> "${ageSeconds / 3_600L} hours ago"
            else -> "${ageSeconds / 86_400L} days ago"
        }
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 1_000L
        private const val TIMESTAMP_FORMAT = "yyyy-MM-dd'T'HH:mm:ss.SSSZ"
    }
}
