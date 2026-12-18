package com.starboy.audiopulse.service

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.MediaStore
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps a rolling diagnostic history and exports it as a readable text file.
 * Android 10+: Downloads/AudioPulse/AudioPulse-diagnostics.txt
 * Android 8/9: app-specific Documents directory.
 */
object DiagnosticLogger {
    private const val TAG = "AudioPulseDiagnostics"
    private const val PREFS_NAME = "audiopulse_diagnostics"
    private const val ENTRIES_KEY = "entries"
    private const val EXPORT_URI_KEY = "export_uri"
    private const val MAX_ENTRIES = 500
    private val lock = Any()

    fun getLogs(context: Context): String {
        synchronized(lock) {
            return context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(ENTRIES_KEY, "").orEmpty()
        }
    }

    fun getLatestEntryTimestamp(context: Context): String? {
        synchronized(lock) {
            val latestEntry = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(ENTRIES_KEY, "")
                .orEmpty()
                .lineSequence()
                .lastOrNull { it.isNotBlank() }
                ?: return null

            return try {
                JSONObject(latestEntry).optString("timestamp").takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to read latest diagnostic timestamp", e)
                null
            }
        }
    }

    fun getEntryCount(context: Context): Int {
        val entries = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(ENTRIES_KEY, "").orEmpty()
        return entries.lineSequence().count { it.isNotBlank() }
    }

    fun createShareExportFile(context: Context): File {
        val appContext = context.applicationContext
        val entries = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(ENTRIES_KEY, "").orEmpty()
        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val directory = File(appContext.cacheDir, "diagnostics").apply { mkdirs() }
        return File(directory, "audiopulse-diagnostics-$timestamp.txt").apply {
            writeText(entries, Charsets.UTF_8)
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            val appContext = context.applicationContext
            val preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            check(preferences.edit().putString(ENTRIES_KEY, "").commit()) {
                "Unable to clear diagnostic history"
            }
            log(
                context = appContext,
                source = "settings",
                event = "APP_LIFECYCLE",
                deviceName = "N/A",
                deviceType = "APP",
                details = "diagnostics_cleared"
            )
        }
    }

    fun log(context: Context, source: String, event: String, deviceName: String,
        deviceType: String, details: String = "", isReplay: Boolean? = null) {
        synchronized(lock) {
            val appContext = context.applicationContext
            val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date())
            val entry = JSONObject().apply {
                put("timestamp", timestamp)
                put("event", event)
                put("deviceName", deviceName)
                put("deviceType", deviceType)
                put("appState", getProcessState())
                put("processAlive", true)
                put("pid", Process.myPid())
                put("source", source)
                put("details", details)
                if (isReplay != null) put("isReplay", isReplay)
            }
            val preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = preferences.getString(ENTRIES_KEY, "").orEmpty()
            val retained = (existing.split('\n').filter { it.isNotBlank() } + entry.toString())
                .takeLast(MAX_ENTRIES).joinToString("\n")
            // History is intentionally not cleared at app launch.
            preferences.edit().putString(ENTRIES_KEY, retained).apply()
            rewriteExportFile(appContext, retained)
            Log.d(TAG, entry.toString())
        }
    }

    fun getForegroundState(): String = getProcessState()

    private fun getProcessState(): String = try {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        when {
            info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "FOREGROUND"
            info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "FOREGROUND_SERVICE"
            else -> "BACKGROUND"
        }
    } catch (e: Exception) {
        Log.w(TAG, "Unable to determine app process importance", e)
        "UNKNOWN"
    }

    private fun rewriteExportFile(context: Context, retainedEntries: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                rewriteDownloadsFile(context, retainedEntries)
            } else {
                val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
                    ?: context.filesDir
                directory.mkdirs()
                File(directory, "AudioPulse-diagnostics.txt").writeText(retainedEntries, Charsets.UTF_8)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to write exported diagnostic log", e)
        }
    }

    private fun rewriteDownloadsFile(context: Context, retainedEntries: String) {
        val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousUri = preferences.getString(EXPORT_URI_KEY, null)?.let(Uri::parse)
        val cacheFile = File.createTempFile("audiopulse-diagnostics-", ".tmp", context.cacheDir)
        var stagingUri: Uri? = null

        try {
            // Finish and close the cache copy before touching the Downloads collection.
            cacheFile.outputStream().buffered().use { output ->
                output.write(retainedEntries.toByteArray(Charsets.UTF_8))
                output.flush()
            }

            val stagingValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, ".AudioPulse-diagnostics-${System.currentTimeMillis()}.tmp")
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AudioPulse")
            }
            stagingUri = context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                stagingValues
            ) ?: throw IllegalStateException("Unable to create temporary Downloads export")

            // Write to a new MediaStore item so a failed copy cannot damage the previous export.
            val input = cacheFile.inputStream().buffered()
            val output = context.contentResolver.openOutputStream(stagingUri, "w")?.buffered()
                ?: throw IllegalStateException("Unable to open temporary Downloads export")
            input.use { source ->
                output.use { destination ->
                    source.copyTo(destination)
                    destination.flush()
                }
            }

            val finalName = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "AudioPulse-diagnostics.txt")
            }
            check(context.contentResolver.update(stagingUri, finalName, null, null) > 0) {
                "Unable to finalize Downloads export"
            }

            check(preferences.edit().putString(EXPORT_URI_KEY, stagingUri.toString()).commit()) {
                "Unable to save Downloads export location"
            }

            if (previousUri != null && previousUri != stagingUri) {
                try {
                    context.contentResolver.delete(previousUri, null, null)
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to remove previous diagnostic export", e)
                }
            }
        } catch (e: Exception) {
            stagingUri?.let {
                try {
                    context.contentResolver.delete(it, null, null)
                } catch (cleanupError: Exception) {
                    Log.w(TAG, "Unable to remove incomplete diagnostic export", cleanupError)
                }
            }
            throw e
        } finally {
            if (cacheFile.exists() && !cacheFile.delete()) {
                Log.w(TAG, "Unable to remove temporary diagnostic cache file")
            }
        }
    }
}
