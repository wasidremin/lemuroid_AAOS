package com.swordfish.lemuroid.car.diag

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends a diagnostics report to the owner's cloudbridge log server, the same receiver the GM CCPA
 * app uploads to (`POST {base}/logs`, JSON `{device, lines}`; ocbm host/gm_ccpa/README.md). The car
 * has no adb, so this is how a report leaves it. Also keeps a copy in the app's files.
 */
object ReportUploader {
    /** From ocbm LogExport.DEFAULT_REMOTE_BASE_URL; editable on the diagnostics screen. */
    const val DEFAULT_BASE_URL = "https://wasidremin.ddnsgeek.com/cloudbridge"

    const val DEVICE = "lemuroid-car"

    private const val PREFS = "car_diagnostics"
    private const val KEY_BASE = "server_base"

    fun baseUrl(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BASE, null) ?: DEFAULT_BASE_URL

    fun setBaseUrl(
        context: Context,
        url: String,
    ) {
        val cleaned = url.trim().trimEnd('/').ifEmpty { DEFAULT_BASE_URL }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_BASE, cleaned).apply()
    }

    /** Writes the report under the app's external files ("diagnostics/"). Returns the file, or null. */
    fun saveCopy(
        context: Context,
        lines: List<String>,
        stamp: String,
    ): File? =
        runCatching {
            val dir = File(context.getExternalFilesDir(null), "diagnostics").apply { mkdirs() }
            File(dir, "report-$stamp.txt").apply { writeText(lines.joinToString("\n")) }
        }.getOrNull()

    /** Blocking: call off the main thread. Returns "HTTP <code>" or the failure's message. */
    fun upload(
        base: String,
        lines: List<String>,
    ): Result<String> =
        runCatching {
            val body = DiagnosticsFormat.logsJson(DEVICE, lines).toByteArray(Charsets.UTF_8)
            val connection = URL("$base/logs").openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 10_000
                connection.readTimeout = 30_000
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("Accept", "application/json")
                connection.outputStream.use { it.write(body) }
                val code = connection.responseCode
                if (code !in 200..299) error("HTTP $code")
                "HTTP $code"
            } finally {
                connection.disconnect()
            }
        }
}
