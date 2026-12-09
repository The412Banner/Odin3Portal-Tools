package com.the412banner.odin3tools.core

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/** Installs an APK through Android's own installer (the user confirms on the system screen). */
object Installer {
    private const val ACTION = "com.the412banner.odin3tools.INSTALL_STATUS"

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    fun allowInstallIntent(ctx: Context) =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    sealed class Outcome {
        data object Installed : Outcome()
        data class Failed(val message: String) : Outcome()
    }

    suspend fun install(ctx: Context, apk: File): Outcome {
        val app = ctx.applicationContext
        val pi = app.packageManager.packageInstaller
        val sessionId = withContext(Dispatchers.IO) {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val id = pi.createSession(params)
            pi.openSession(id).use { s ->
                apk.inputStream().use { input ->
                    s.openWrite("base.apk", 0, apk.length()).use { out ->
                        input.copyTo(out)
                        s.fsync(out)
                    }
                }
            }
            id
        }
        return suspendCancellableCoroutine { cont ->
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    if (i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != sessionId) return
                    when (val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                        PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                            val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                                i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                            } else {
                                @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_INTENT)
                            }
                            if (confirm != null) {
                                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { c.startActivity(confirm) }
                            }
                        }
                        PackageInstaller.STATUS_SUCCESS -> {
                            runCatching { app.unregisterReceiver(this) }
                            if (cont.isActive) cont.resume(Outcome.Installed)
                        }
                        else -> {
                            runCatching { app.unregisterReceiver(this) }
                            val msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $st"
                            if (cont.isActive) cont.resume(Outcome.Failed(msg))
                        }
                    }
                }
            }
            ContextCompat.registerReceiver(app, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
            val intent = Intent(ACTION).setPackage(app.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            val pending = PendingIntent.getBroadcast(app, sessionId, intent, flags)
            pi.openSession(sessionId).use { it.commit(pending.intentSender) }
            cont.invokeOnCancellation { runCatching { app.unregisterReceiver(receiver) } }
        }
    }
}
