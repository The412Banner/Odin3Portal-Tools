package com.the412banner.odin3tools

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.the412banner.odin3tools.core.NpuPower
import com.the412banner.odin3tools.core.NpuState
import com.the412banner.odin3tools.core.Prefs
import com.the412banner.odin3tools.core.Shell
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Quick Settings tile: NPU on/off with root. Works only after the user turned the NPU on (or off) in the app once,
 * which shows the risk dialog; until then, and without root, a tap opens the app. Locked on untested chips/kernels.
 */
class NpuTileService : TileService() {
    private var watch: Job? = null
    @Volatile private var known: NpuState = NpuState.UNKNOWN

    override fun onStartListening() {
        super.onStartListening()
        draw()
        watch?.cancel()
        watch = NpuPower.scope.launch {
            NpuPower.ready(this@NpuTileService)
            known = NpuPower.state()
            draw()
            NpuPower.op.collect { op ->
                if (op == null) known = NpuPower.state()
                draw()
            }
        }
    }

    override fun onStopListening() {
        watch?.cancel(); watch = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (!NpuPower.supported() || NpuPower.op.value != null) return
        if (!Prefs(this).npuTileAck || !Shell.rooted) { openApp(); return }
        if (isLocked) unlockAndRun { toggle() } else toggle()
    }

    private fun toggle() {
        val turnOn = known != NpuState.RUNNING
        NpuPower.scope.launch {
            if (turnOn) NpuPower.on(applicationContext) else NpuPower.off(applicationContext)
            known = NpuPower.state()
            draw()
            NpuPower.updateTile(applicationContext)
        }
    }

    private fun draw() {
        val t = qsTile ?: return
        val op = NpuPower.op.value
        when {
            !NpuPower.supported() -> { t.state = Tile.STATE_UNAVAILABLE; t.subtitle = "Not supported" }
            op == NpuPower.Op.STARTING -> { t.state = Tile.STATE_ACTIVE; t.subtitle = "Starting…" }
            op == NpuPower.Op.STOPPING -> { t.state = Tile.STATE_INACTIVE; t.subtitle = "Stopping…" }
            known == NpuState.RUNNING -> { t.state = Tile.STATE_ACTIVE; t.subtitle = "On" }
            known == NpuState.UNKNOWN -> { t.state = Tile.STATE_INACTIVE; t.subtitle = if (Shell.rooted) "Unknown" else "Open app" }
            else -> { t.state = Tile.STATE_INACTIVE; t.subtitle = "Off" }
        }
        if (!Prefs(this).npuTileAck && NpuPower.supported() && op == null) t.subtitle = "Set up in app"
        t.label = "NPU"
        t.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}
