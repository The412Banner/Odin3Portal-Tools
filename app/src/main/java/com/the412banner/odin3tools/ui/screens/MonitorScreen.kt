package com.the412banner.odin3tools.ui.screens

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.the412banner.odin3tools.core.Shell
import com.the412banner.odin3tools.core.Storage
import com.the412banner.odin3tools.core.monitor.MonitorHub
import com.the412banner.odin3tools.core.monitor.MonitorLogs
import com.the412banner.odin3tools.core.monitor.MonitorSampler
import com.the412banner.odin3tools.core.monitor.MonitorService
import com.the412banner.odin3tools.core.monitor.RecState
import com.the412banner.odin3tools.core.monitor.Sample
import com.the412banner.odin3tools.core.monitor.Temp
import com.the412banner.odin3tools.ui.components.AppCard
import com.the412banner.odin3tools.ui.components.AppDialog
import com.the412banner.odin3tools.ui.components.Banner
import com.the412banner.odin3tools.ui.components.BusyButton
import com.the412banner.odin3tools.ui.components.FitRow
import com.the412banner.odin3tools.ui.components.LeadIcon
import com.the412banner.odin3tools.ui.components.MonoText
import com.the412banner.odin3tools.ui.components.SectionTitle
import com.the412banner.odin3tools.ui.components.StatusTile
import com.the412banner.odin3tools.ui.components.Tone
import com.the412banner.odin3tools.ui.components.ToneChip
import com.the412banner.odin3tools.ui.components.TwoPane
import com.the412banner.odin3tools.ui.components.gridColumns
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class MonitorViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()

    val sample: StateFlow<Sample?> = MonitorHub.latest
    val rec: StateFlow<RecState> = MonitorHub.rec
    val logs = MutableStateFlow<List<MonitorLogs.Entry>>(emptyList())
    val fileAccess = MutableStateFlow(Storage.hasFileAccess())
    val rooted = MutableStateFlow(Shell.rooted)
    private var live: Job? = null

    init {
        viewModelScope.launch {
            var was = rec.value.active
            rec.collect { r -> if (r.active != was) { was = r.active; refreshLogs() } }
        }
    }

    /** Samples about once a second while the screen is visible (the recording service samples while it runs). */
    fun startLive() {
        fileAccess.value = Storage.hasFileAccess()
        rooted.value = Shell.rooted
        refreshLogs()
        if (live?.isActive == true) return
        live = viewModelScope.launch {
            while (isActive) {
                val t0 = SystemClock.elapsedRealtime()
                if (!rec.value.active) runCatching { MonitorHub.latest.value = MonitorSampler.sample(ctx, foreground = false) }
                rooted.value = Shell.rooted
                delay((1000 - (SystemClock.elapsedRealtime() - t0)).coerceAtLeast(100))
            }
        }
    }

    fun stopLive() { live?.cancel(); live = null }

    fun startRecording() { MonitorService.start(ctx) }
    fun stopRecording() { MonitorService.stop(ctx) }

    fun refreshLogs() { viewModelScope.launch { logs.value = MonitorLogs.list(ctx) } }

    fun delete(e: MonitorLogs.Entry) { viewModelScope.launch { MonitorLogs.delete(e); refreshLogs() } }

    fun share(e: MonitorLogs.Entry, open: (Intent) -> Unit) {
        viewModelScope.launch { runCatching { MonitorLogs.shareIntent(ctx, e) }.onSuccess(open) }
    }
}

private data class Tile(val icon: ImageVector, val label: String, val value: String, val detail: String?, val tone: Tone?)

private const val NONE = "—"

@Composable
fun MonitorScreen(wide: Boolean) {
    val vm: MonitorViewModel = viewModel()
    val s by vm.sample.collectAsStateWithLifecycle()
    val rec by vm.rec.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val access by vm.fileAccess.collectAsStateWithLifecycle()
    val rooted by vm.rooted.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var askDelete by remember { mutableStateOf<MonitorLogs.Entry?>(null) }

    LifecycleStartEffect(Unit) {
        vm.startLive()
        onStopOrDispose { vm.stopLive() }
    }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.startRecording() }
    val startRec: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.startRecording()
    }

    TwoPane(
        wide,
        left = { LiveSection(s, rooted) },
        right = { fill ->
            val body: @Composable ColumnScope.() -> Unit = {
                RecordCard(rec, rooted, access, onStart = startRec, onStop = vm::stopRecording,
                    onAllowFiles = { runCatching { ctx.startActivity(Storage.fileAccessIntent(ctx)) } })
                LogList(logs, rec, onShare = { e -> vm.share(e) { runCatching { ctx.startActivity(it) } } }, onDelete = { askDelete = it })
            }
            if (fill) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), content = body) else body()
        },
    )

    askDelete?.let { e ->
        AppDialog(
            onDismissRequest = { askDelete = null },
            icon = { Icon(Icons.Rounded.Delete, null) },
            title = { Text("Delete log?") },
            text = { Text(e.file.name) },
            confirmButton = { TextButton({ askDelete = null; vm.delete(e) }) { Text("Delete") } },
            dismissButton = { TextButton({ askDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LiveSection(s: Sample?, rooted: Boolean) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ToneChip(if (rooted) "Root: ${Shell.via.label}" else "No root", if (rooted) Tone.OK else Tone.WARN)
        val ts = s?.thermalStatus
        ToneChip(
            "Android thermal: " + (ts?.let { MonitorSampler.THERMAL_STATUS.getOrNull(it) } ?: NONE),
            when { ts == null || ts == 0 -> Tone.NEUTRAL; ts <= 2 -> Tone.WARN; else -> Tone.ERR },
        )
    }
    val missing = if (rooted) "not readable" else "needs root"

    SectionTitle("Temperatures")
    val temps = s?.temps.orEmpty().map { tempTile(it, missing) } +
        Tile(Icons.Rounded.Thermostat, "Battery", s?.battC?.let { c(it) } ?: NONE, null, null)
    TileGrid(if (s == null) placeholder(6) else temps)

    SectionTitle("Clocks")
    val clocks = s?.clusters.orEmpty().map { cl ->
        Tile(
            Icons.Rounded.Memory, cl.label.replaceFirst("cpu", "CPU "), cl.curMhz?.let { "$it MHz" } ?: NONE,
            when {
                cl.capMhz != null && cl.maxMhz != null && cl.capMhz < cl.maxMhz -> "capped ${cl.capMhz} of ${cl.maxMhz}"
                cl.maxMhz != null -> "max ${cl.maxMhz}"
                else -> null
            },
            null,
        )
    } + listOfNotNull(
        s?.let {
            Tile(
                Icons.Rounded.Speed, "GPU", it.gpuMhz?.let { m -> "$m MHz" } ?: NONE,
                listOfNotNull(it.gpuBusy?.let { b -> "busy $b %" }, it.gpuCapMhz?.let { m -> "cap $m" }).joinToString(" · ").ifEmpty { missing },
                null,
            )
        },
    )
    TileGrid(if (s == null) placeholder(3) else clocks)

    SectionTitle("Battery")
    val batt = if (s == null) placeholder(2) else {
        val charging = (s.battMa ?: 0) > 0
        listOf(
            Tile(
                if (charging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryFull, "Battery",
                s.battPct?.let { "$it %" } ?: NONE, s.battStatus, null,
            ),
            Tile(
                Icons.Rounded.Bolt, if (charging) "Power in" else "Power draw",
                s.battW?.let { String.format(Locale.US, "%.2f W", abs(it)) } ?: NONE,
                listOfNotNull(
                    s.battMa?.let { "${abs(it)} mA" },
                    s.battMv?.let { String.format(Locale.US, "%.2f V", it / 1000f) },
                ).joinToString(" · ").ifEmpty { null },
                null,
            ),
        )
    }
    TileGrid(batt)
    Spacer(Modifier.height(4.dp))
}

private fun c(v: Float) = String.format(Locale.US, "%.1f °C", v)

private fun tempTile(t: Temp, missing: String): Tile {
    val v = t.c
    val first = t.limits.firstOrNull()?.second
    val tone = when {
        v == null || first == null -> null
        v >= first -> Tone.ERR
        v >= first - t.warnMargin -> Tone.WARN
        else -> null
    }
    val detail = if (v == null) missing else t.limits.joinToString(" · ") { (n, l) -> "$n ${l.toInt()}°" }.ifEmpty { null }
    return Tile(Icons.Rounded.Thermostat, t.label, v?.let { c(it) } ?: NONE, detail, tone)
}

private fun placeholder(n: Int) = List(n) { Tile(Icons.Rounded.Timeline, "Reading…", NONE, null, null) }

@Composable
private fun TileGrid(tiles: List<Tile>, minCell: Dp = 150.dp, max: Int = 3) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = gridColumns(maxWidth, minCell, max)
        Column {
            tiles.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { t -> StatusTile(t.icon, t.label, t.value, t.detail, t.tone, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun RecordCard(rec: RecState, rooted: Boolean, access: Boolean, onStart: () -> Unit, onStop: () -> Unit, onAllowFiles: () -> Unit) {
    SectionTitle("Game log")
    AppCard {
        FitRow(
            control = {
                if (rec.active) BusyButton("Stop", Icons.Rounded.Stop, onStop, style = "tonal")
                else BusyButton("Start", Icons.Rounded.FiberManualRecord, onStart)
            },
            controlWidth = 120.dp,
            lead = { LeadIcon(if (rec.active) Icons.Rounded.FiberManualRecord else Icons.Rounded.Timeline, if (rec.active) Tone.ERR else Tone.NEUTRAL) },
        ) {
            Text(if (rec.active) "Recording" else "Not recording", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = if (rec.active) {
                val sec = ((System.currentTimeMillis() - rec.startedAt) / 1000).coerceAtLeast(0)
                "${rec.samples} samples · " + String.format(Locale.US, "%d:%02d", sec / 60, sec % 60)
            } else "One line per second, keeps running while a game is in front"
            Text(sub, fontSize = 12.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        rec.path?.let { MonoText(it, Modifier.padding(top = 10.dp)) }
        rec.note?.let { Text(it, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
        if (!rooted) Text(
            "Without root the app column stays empty.", fontSize = 12.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
        )
    }
    rec.error?.let { Banner(Tone.ERR, Icons.Rounded.Warning, "Recording failed", it) }
    if (!access) Banner(Tone.WARN, Icons.Rounded.Folder, "Logs stay in the app", "Allow file access to save them in Download/${MonitorLogs.REL_DIR}.") {
        TextButton(onAllowFiles) { Text("Allow file access") }
    }
}

@Composable
private fun LogList(logs: List<MonitorLogs.Entry>, rec: RecState, onShare: (MonitorLogs.Entry) -> Unit, onDelete: (MonitorLogs.Entry) -> Unit) {
    SectionTitle("Recent logs")
    AppCard {
        if (logs.isEmpty()) Text("No logs yet", fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
        logs.forEachIndexed { i, e ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp))
            val recording = rec.active && rec.path == e.file.path
            FitRow(
                control = {
                    Row {
                        IconButton({ onShare(e) }) { Icon(Icons.Rounded.Share, "Share") }
                        IconButton({ onDelete(e) }, enabled = !recording) { Icon(Icons.Rounded.Delete, "Delete") }
                    }
                },
                controlWidth = 96.dp,
            ) {
                Text(e.file.name, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val where = if (e.inDownload) "Download" else "in app"
                Text(
                    listOf(fmt.format(Date(e.time)), size(e.size), if (recording) "recording" else where).joinToString(" · "),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun size(b: Long) = when {
    b >= 1_048_576 -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
    b >= 1024 -> "${b / 1024} KB"
    else -> "$b B"
}
