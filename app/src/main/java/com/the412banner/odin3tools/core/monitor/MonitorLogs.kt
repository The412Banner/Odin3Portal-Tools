package com.the412banner.odin3tools.core.monitor

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.the412banner.odin3tools.core.Shell
import com.the412banner.odin3tools.core.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Monitor CSV files. With "All files access" they are written straight to Download/O3PTools/logs; without it they are
 * written inside the app and, with root, copied to Download when the recording stops.
 */
object MonitorLogs {
    const val REL_DIR = "O3PTools/logs"
    private const val PREFIX = "monitor-"

    data class Entry(val file: File, val inDownload: Boolean, val size: Long, val time: Long)

    fun downloadDir() = File(Storage.path(REL_DIR))
    fun privateDir(ctx: Context) = File(ctx.filesDir, "monitor-logs")

    fun newName(): String = PREFIX + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".csv"

    /** Where a new recording goes: Download when the app may write there, otherwise app storage. */
    fun newFile(ctx: Context, name: String): File {
        if (Storage.hasFileAccess()) {
            val d = downloadDir()
            if (d.isDirectory || d.mkdirs()) return File(d, name)
        }
        return File(privateDir(ctx).apply { mkdirs() }, name)
    }

    fun isInDownload(f: File) = f.parentFile?.absolutePath == downloadDir().absolutePath

    suspend fun list(ctx: Context, max: Int = 20): List<Entry> = withContext(Dispatchers.IO) {
        fun scan(d: File, dl: Boolean) = d.listFiles { f -> f.isFile && f.name.startsWith(PREFIX) && f.name.endsWith(".csv") }
            ?.map { Entry(it, dl, it.length(), it.lastModified()) }.orEmpty()
        val all = (if (Storage.hasFileAccess()) scan(downloadDir(), true) else emptyList()) + scan(privateDir(ctx), false)
        all.sortedByDescending { it.time }.take(max)
    }

    /** Copies an app-storage log to Download with root (used when the app has no file access). */
    suspend fun copyToDownload(ctx: Context, f: File): Boolean =
        Storage.copyIn(ctx, listOf(f to "$REL_DIR/${f.name}")).isSuccess

    /** Deletes the log; for an app-storage log also the copy made in Download at the end of the recording. */
    suspend fun delete(e: Entry): Boolean = withContext(Dispatchers.IO) {
        val ok = e.file.delete() || !e.file.exists()
        if (!e.inDownload && Shell.rooted) Shell.su("rm -f ${Shell.quote(Storage.path("$REL_DIR/${e.file.name}"))}")
        ok
    }

    /** Share sheet for a log (copied to the cache folder the FileProvider serves). */
    suspend fun shareIntent(ctx: Context, e: Entry): Intent = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val out = File(dir, e.file.name)
        e.file.inputStream().use { i -> out.outputStream().use { i.copyTo(it) } }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", out)
        val send = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, e.file.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Intent.createChooser(send, "Share ${e.file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** CSV layout: one row per sample; cluster columns follow the device's cpufreq policies. */
object MonitorCsv {
    private val TIME = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US) // device time zone

    private val TEMP_KEYS = listOf("cpu" to "cpu_max_c", "gpu" to "gpu_max_c", "skin" to "skin_c", "board" to "board_c", "ddr" to "ddr_c")

    fun header(s: Sample): String = (
        listOf("local_time", "app") +
            s.clusters.map { it.label.replace('-', '_') + "_mhz" } +
            listOf("gpu_mhz", "gpu_busy_pct") +
            TEMP_KEYS.map { it.second } +
            listOf("battery_c", "battery_pct", "battery_ma", "battery_mv", "battery_w", "android_thermal_status")
        ).joinToString(",") + "\n"

    fun row(s: Sample): String {
        fun n(v: Number?) = v?.toString().orEmpty()
        fun f1(v: Float?) = v?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
        fun f2(v: Float?) = v?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
        val cells = listOf(synchronized(TIME) { TIME.format(Date(s.time)) }, esc(s.app.orEmpty())) +
            s.clusters.map { n(it.curMhz) } +
            listOf(n(s.gpuMhz), n(s.gpuBusy)) +
            TEMP_KEYS.map { f1(s.temp(it.first)?.c) } +
            listOf(f1(s.battC), n(s.battPct), n(s.battMa), n(s.battMv), f2(s.battW), n(s.thermalStatus))
        return cells.joinToString(",") + "\n"
    }

    private fun esc(v: String) = if (v.any { it == ',' || it == '"' || it == '\n' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
}
