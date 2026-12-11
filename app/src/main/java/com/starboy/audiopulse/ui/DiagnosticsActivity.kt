package com.starboy.audiopulse.ui

import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.starboy.audiopulse.BuildConfig
import com.starboy.audiopulse.R
import com.starboy.audiopulse.service.DiagnosticLogger

class DiagnosticsActivity : AppCompatActivity() {
    private lateinit var entryCount: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_diagnostics)

        val exportButton = findViewById<Button>(R.id.export_diagnostics_button)
        val clearButton = findViewById<Button>(R.id.clear_diagnostics_button)
        entryCount = findViewById(R.id.diagnostics_entry_count)
        val buildLabel = findViewById<TextView>(R.id.diagnostics_build_label)

        refreshDiagnosticCount()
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

        clearButton.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Clear diagnostics")
                .setMessage("Clear all diagnostic entries? Export first if you need them.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear") { _, _ ->
                    DiagnosticLogger.clear(this)
                    refreshDiagnosticCount()
                }
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDiagnosticCount()
    }

    private fun refreshDiagnosticCount() {
        val count = DiagnosticLogger.getEntryCount(this)
        entryCount.text = "$count stored ${if (count == 1) "entry" else "entries"}"
    }
}
