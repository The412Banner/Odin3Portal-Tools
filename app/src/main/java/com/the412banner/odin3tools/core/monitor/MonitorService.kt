package com.the412banner.odin3tools.core.monitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.the412banner.odin3tools.R
import com.the412banner.odin3tools.core.Shell
import com.the412banner.odin3tools.core.Storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Game log: samples once a second into a CSV file while any app is in front. Runs as a foreground service with an
 * ongoing notification (Stop button). Not restarted by the system after the app process ends.
 */
class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var stopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stop() else start()
        return START_NOT_STICKY
    }

    private fun start() {
        if (job?.isActive == true) return
        stopping = false
        channel()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, notification("Starting…", System.currentTimeMillis()), type)
        job = scope.launch { record() }
    }

    private fun stop() {
        if (stopping) return
        stopping = true
        scope.launch {
            job?.cancelAndJoin()
            withContext(Dispatchers.Main) {
                ServiceCompat.stopForeground(this@MonitorService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        MonitorHub.rec.update { if (it.active) it.copy(active = false) else it }
        super.onDestroy()
    }

    private suspend fun record() {
        val ctx = applicationContext
        val file = MonitorLogs.newFile(ctx, MonitorLogs.newName())
        val writer = runCatching { file.bufferedWriter() }.getOrElse {
            MonitorHub.rec.value = RecState(error = "Could not create ${file.path}: ${it.message}")
            stop()
            return
        }
        val started = System.currentTimeMillis()
        MonitorHub.rec.value = RecState(active = true, path = file.path, startedAt = started)
        var n = 0
        var next = SystemClock.elapsedRealtime()
        var error: String? = null
        try {
            while (currentCoroutineContext().isActive) {
                val s = MonitorSampler.sample(ctx, foreground = Shell.rooted)
                MonitorHub.latest.value = s
                if (n == 0) writer.write(MonitorCsv.header(s))
                writer.write(MonitorCsv.row(s))
                writer.flush()
                n++
                MonitorHub.rec.update { it.copy(samples = n) }
                if (n == 1 || n % 3 == 0) notifyProgress(s, n, started)
                next += 1000
                val wait = next - SystemClock.elapsedRealtime()
                if (wait > 0) delay(wait) else next = SystemClock.elapsedRealtime()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Recording stopped: ${e.message}"
        } finally {
            withContext(NonCancellable) {
                runCatching { writer.close() }
                val note = finish(ctx, file, n)
                MonitorHub.rec.value = RecState(active = false, path = file.path, samples = n, startedAt = started, note = note, error = error)
                if (error != null) stop()
            }
        }
    }

    private suspend fun finish(ctx: Context, file: File, n: Int): String? {
        if (n == 0) { file.delete(); return "No samples written" }
        return if (MonitorLogs.isInDownload(file)) {
            Storage.scan(ctx, listOf(file.path))
            null
        } else if (Shell.rooted && MonitorLogs.copyToDownload(ctx, file)) {
            "Copied to Download/${MonitorLogs.REL_DIR}"
        } else "Saved in the app; use Share to get it out"
    }

    private fun notifyProgress(s: Sample, n: Int, started: Long) {
        val parts = buildList {
            add("$n samples")
            s.temp("cpu")?.c?.let { add("CPU ${it.toInt()}°") }
            s.temp("gpu")?.c?.let { add("GPU ${it.toInt()}°") }
            s.battW?.let { add(String.format(Locale.US, "%.1f W", kotlin.math.abs(it))) }
        }
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, notification(parts.joinToString(" · "), started))
    }

    private fun channel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Game log", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        }
    }

    private fun notification(text: String, started: Long): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, MonitorService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_monitor)
            .setContentTitle("Recording game log")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setWhen(started)
            .setUsesChronometer(true)
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply { if (open != null) setContentIntent(PendingIntent.getActivity(this@MonitorService, 0, open, PendingIntent.FLAG_IMMUTABLE)) }
            .addAction(0, "Stop", stopPi)
            .build()
    }

    companion object {
        const val ACTION_START = "com.the412banner.odin3tools.monitor.START"
        const val ACTION_STOP = "com.the412banner.odin3tools.monitor.STOP"
        private const val CHANNEL = "monitor"
        private const val NOTIF_ID = 4101

        fun start(ctx: Context) =
            ContextCompat.startForegroundService(ctx, Intent(ctx, MonitorService::class.java).setAction(ACTION_START))

        fun stop(ctx: Context) {
            if (MonitorHub.rec.value.active) ctx.startService(Intent(ctx, MonitorService::class.java).setAction(ACTION_STOP))
        }
    }
}
