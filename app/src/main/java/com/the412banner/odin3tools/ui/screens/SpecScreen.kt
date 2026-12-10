package com.the412banner.odin3tools.ui.screens

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.the412banner.odin3tools.BuildConfig
import com.the412banner.odin3tools.core.Shell
import com.the412banner.odin3tools.core.Storage
import com.the412banner.odin3tools.core.spec.FactKind
import com.the412banner.odin3tools.core.spec.Mark
import com.the412banner.odin3tools.core.spec.SpecBuilder
import com.the412banner.odin3tools.core.spec.SpecHtml
import com.the412banner.odin3tools.core.spec.SpecProbe
import com.the412banner.odin3tools.core.spec.SpecSheet
import com.the412banner.odin3tools.core.spec.ThermalPart
import com.the412banner.odin3tools.ui.components.AppCard
import com.the412banner.odin3tools.ui.components.Banner
import com.the412banner.odin3tools.ui.components.BusyButton
import com.the412banner.odin3tools.ui.components.FitRow
import com.the412banner.odin3tools.ui.components.LeadIcon
import com.the412banner.odin3tools.ui.components.SectionTitle
import com.the412banner.odin3tools.ui.components.StatusTile
import com.the412banner.odin3tools.ui.components.Tone
import com.the412banner.odin3tools.ui.components.TwoPane
import com.the412banner.odin3tools.ui.components.gridColumns
import com.the412banner.odin3tools.ui.components.textRoom
import com.the412banner.odin3tools.ui.theme.LocalExtra
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SpecViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application get() = getApplication()

    val sheet = MutableStateFlow<SpecSheet?>(null)
    /** Step text while a scan runs, null when idle. */
    val step = MutableStateFlow<String?>(null)
    val progress = MutableStateFlow(0f)
    val message = MutableStateFlow<String?>(null)
    private var html: String? = null
    private val _intents = MutableSharedFlow<Intent>(extraBufferCapacity = 4)
    val intents = _intents.asSharedFlow()

    fun make() {
        if (step.value != null) return
        viewModelScope.launch {
            message.value = null
            try {
                val root = Shell.rooted
                step.value = "Reading the system"; progress.value = 0.1f
                val raw = SpecProbe.script(root)
                step.value = "Reading the graphics driver"; progress.value = 0.7f
                val api = SpecProbe.api(ctx, root)
                step.value = "Building the page"; progress.value = 0.9f
                val s = withContext(Dispatchers.Default) { SpecBuilder.build(raw, api, Shell.via, System.currentTimeMillis()) }
                html = withContext(Dispatchers.Default) { SpecHtml.build(s, BuildConfig.VERSION_NAME) }
                sheet.value = s
                progress.value = 1f
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message.value = "Failed: ${e.message}"
            } finally {
                step.value = null
            }
        }
    }

    private fun fileName(s: SpecSheet): String {
        val model = s.model.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifBlank { "device" }
        return "spec-sheet-$model-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(s.time))}.html"
    }

    fun save() {
        val s = sheet.value ?: return
        val text = html ?: return
        val name = fileName(s)
        viewModelScope.launch {
            val rel = "O3PTools/$name"
            message.value = if (Storage.canUse()) {
                Storage.writeText(ctx, rel, text).fold({ "Saved to Download/$rel" }, { "Could not save: ${it.message}" })
            } else withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(ctx.getExternalFilesDir(null), name)
                    f.writeText(text)
                    "Saved to ${f.absolutePath} (allow file access to save in Download)"
                }.getOrElse { "Could not save: ${it.message}" }
            }
        }
    }

    fun share() {
        val s = sheet.value ?: return
        val name = fileName(s)
        viewModelScope.launch {
            val uri = cacheUri(name) ?: run { message.value = "Could not prepare the file"; return@launch }
            val send = Intent(Intent.ACTION_SEND).setType("text/html")
                .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, name)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(name, uri)
            _intents.emit(Intent.createChooser(send, "Share spec sheet"))
        }
    }

    fun open() {
        val s = sheet.value ?: return
        val name = fileName(s)
        viewModelScope.launch {
            val uri = cacheUri(name) ?: run { message.value = "Could not prepare the file"; return@launch }
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "text/html")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            view.clipData = ClipData.newRawUri(name, uri)
            _intents.emit(view)
        }
    }

    fun note(text: String) { message.value = text }

    private suspend fun cacheUri(name: String): Uri? = withContext(Dispatchers.IO) {
        val text = html ?: return@withContext null
        runCatching {
            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
            dir.listFiles { f -> f.name.startsWith("spec-sheet-") && f.name != name }?.forEach { it.delete() }
            val f = File(dir, name)
            f.writeText(text)
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        }.getOrNull()
    }
}

@Composable
fun SpecScreen(wide: Boolean) {
    val vm: SpecViewModel = viewModel()
    val sheet by vm.sheet.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scroll = rememberScrollState()

    LaunchedEffect(vm) {
        vm.intents.collect { i ->
            try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) { vm.note("No app found to open it") }
        }
    }

    TwoPane(wide, scroll, left = {
        AppCard {
            FitRow(
                control = { BusyButton("Make spec sheet", Icons.Rounded.Description, { vm.make() }, busy = step != null) },
                controlWidth = 200.dp,
                lead = { LeadIcon(Icons.Rounded.Description, Tone.PRIMARY) },
            ) {
                Text("Spec sheet", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text("Reads this device and makes an HTML page. Changes nothing. Serial numbers, addresses and names are left out.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val p by animateFloatAsState(progress, tween(350), label = "spec")
            AnimatedVisibility(step != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(Modifier.padding(top = 12.dp)) {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
                    Text(step.orEmpty(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
            if (sheet == null && message != null) Text(message.orEmpty(), fontSize = 12.sp, color = LocalExtra.current.err, modifier = Modifier.padding(top = 8.dp))
        }
        if (!Shell.rooted) Banner(Tone.INFO, Icons.Rounded.Info, null, "No root: fields that need root show as unknown.")

        val s = sheet
        if (s != null) {
            AppCard {
                Text(s.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val made = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(s.time))
                val how = if (s.rooted) "with root (${s.rootLabel})" else "without root"
                Text("$made · $how" + if (s.unknown > 0) " · ${s.unknown} unknown" else "",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BusyButton("Save", Icons.Rounded.Download, { vm.save() }, style = "tonal")
                    BusyButton("Share", Icons.Rounded.Share, { vm.share() }, style = "outline")
                    BusyButton("Open", Icons.Rounded.OpenInBrowser, { vm.open() }, style = "outline")
                }
                if (message != null) Text(message.orEmpty(), fontSize = 12.sp, lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
            Facts(s)
        }
    }, right = { fill ->
        val s = sheet
        if (s != null) {
            if (fill) Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Details(s); Spacer(Modifier.height(8.dp)) }
            else Details(s)
        } else if (fill) {
            AppCard {
                Text("The full sheet shows here.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    })
}

private fun factIcon(k: FactKind): ImageVector = when (k) {
    FactKind.CHIP -> Icons.Rounded.Memory
    FactKind.CPU -> Icons.Rounded.Speed
    FactKind.GPU -> Icons.Rounded.DeveloperBoard
    FactKind.RAM -> Icons.Rounded.Storage
    FactKind.STORAGE -> Icons.Rounded.SdStorage
    FactKind.DISPLAY -> Icons.Rounded.StayCurrentLandscape
    FactKind.BATTERY -> Icons.Rounded.BatteryChargingFull
    FactKind.ANDROID -> Icons.Rounded.Android
    FactKind.NPU -> Icons.Rounded.Psychology
    FactKind.ROOT -> Icons.Rounded.AdminPanelSettings
}

private fun tone(m: Mark): Tone? = when (m) {
    Mark.GOOD -> Tone.OK
    Mark.WARN -> Tone.WARN
    Mark.BAD -> Tone.ERR
    Mark.NONE -> null
}

@Composable
private fun Facts(s: SpecSheet) {
    SectionTitle("Key facts")
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val cols = gridColumns(maxWidth, 150.dp, 3)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            s.facts.chunked(cols).forEach { line ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    line.forEach { f ->
                        StatusTile(factIcon(f.kind), f.label, f.value, f.detail, tone(f.mark), Modifier.weight(1f).fillMaxHeight())
                    }
                    repeat(cols - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Details(s: SpecSheet) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Card content is the width minus the card padding (2 x 14 dp).
        val stacked = textRoom(maxWidth - 28.dp) < 300.dp
        Column {
            s.sections.forEach { sec ->
                SectionTitle(sec.title)
                AppCard {
                    sec.rows.forEachIndexed { i, r ->
                        if (i > 0) HorizontalDivider(color = LocalExtra.current.outlineV)
                        KeyValue(r.key, s.shown(r), r.mark, r.value == null, stacked)
                    }
                }
            }
            val t = s.thermal
            SectionTitle("Temperature limits")
            AppCard {
                if (t.parts.isEmpty()) KeyValue("Kernel limits", if (s.rooted) "not readable" else "needs root", Mark.NONE, true, stacked)
                var first = t.parts.isEmpty()
                t.parts.forEach { part ->
                    if (!first) HorizontalDivider(color = LocalExtra.current.outlineV)
                    first = false
                    KeyValue("${part.part} ×${part.sensors}", partText(part), Mark.NONE, false, stacked)
                }
                val extra = buildList {
                    if (t.skin.isNotEmpty()) add("Android skin levels" to t.skin.joinToString(" · ") { "${it.name} ${num(it.celsius)}" })
                    t.hal.forEach { (k, v) -> add((if (k == "CPU" || k == "GPU" || k == "Battery") "Android $k levels" else k) to v) }
                    t.now?.let { add("Now" to it) }
                    t.status?.let { add("Thermal status" to it) }
                }
                extra.forEach { (k, v) ->
                    HorizontalDivider(color = LocalExtra.current.outlineV)
                    KeyValue(k, v, Mark.NONE, false, stacked)
                }
            }
        }
    }
}

private fun partText(p: ThermalPart): String = listOfNotNull(
    p.slows.takeIf { it.isNotEmpty() }?.let { "slows " + it.joinToString(" · ") },
    p.hot.takeIf { it.isNotEmpty() }?.let { "hot " + it.joinToString(" · ") },
    p.critical.takeIf { it.isNotEmpty() }?.let { "critical " + it.joinToString(" · ") },
).joinToString("  |  ") + " °C"

private fun num(f: Float): String = if (f == Math.round(f).toFloat()) Math.round(f).toString() else "%.1f".format(Locale.US, f)

@Composable
private fun KeyValue(key: String, value: String, mark: Mark, unknown: Boolean, stacked: Boolean) {
    val x = LocalExtra.current
    val cs = MaterialTheme.colorScheme
    val color = when {
        unknown -> cs.onSurfaceVariant.copy(alpha = 0.6f)
        mark == Mark.GOOD -> x.ok
        mark == Mark.WARN -> x.warn
        mark == Mark.BAD -> x.err
        else -> cs.onSurface
    }
    if (stacked) {
        Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
            Text(key, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
            Text(value, fontSize = 13.5.sp, lineHeight = 18.sp, color = color)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
            Text(key, Modifier.weight(0.36f).padding(end = 10.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp, color = cs.onSurfaceVariant)
            Text(value, Modifier.weight(0.64f), fontSize = 13.5.sp, lineHeight = 18.sp, color = color)
        }
    }
}
