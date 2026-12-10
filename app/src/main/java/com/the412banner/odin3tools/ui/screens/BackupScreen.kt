package com.the412banner.odin3tools.ui.screens

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.the412banner.odin3tools.core.Kind
import com.the412banner.odin3tools.core.LineBuffer
import com.the412banner.odin3tools.core.RootVia
import com.the412banner.odin3tools.core.Shell
import com.the412banner.odin3tools.core.Storage
import com.the412banner.odin3tools.core.backup.BackupSource
import com.the412banner.odin3tools.core.backup.BootBackup
import com.the412banner.odin3tools.core.backup.BootPart
import com.the412banner.odin3tools.core.backup.BootProps
import com.the412banner.odin3tools.core.backup.CheckState
import com.the412banner.odin3tools.core.backup.Restore
import com.the412banner.odin3tools.core.backup.RestorePlan
import com.the412banner.odin3tools.core.backup.Saf
import com.the412banner.odin3tools.core.classify
import com.the412banner.odin3tools.ui.components.AppCard
import com.the412banner.odin3tools.ui.components.Banner
import com.the412banner.odin3tools.ui.components.BusyButton
import com.the412banner.odin3tools.ui.components.Console
import com.the412banner.odin3tools.ui.components.FitRow
import com.the412banner.odin3tools.ui.components.LeadIcon
import com.the412banner.odin3tools.ui.components.MonoText
import com.the412banner.odin3tools.ui.components.RiskDialog
import com.the412banner.odin3tools.ui.components.SectionTitle
import com.the412banner.odin3tools.ui.components.Tone
import com.the412banner.odin3tools.ui.components.ToneChip
import com.the412banner.odin3tools.ui.components.TwoPane
import com.the412banner.odin3tools.ui.theme.LocalExtra
import com.the412banner.odin3tools.ui.theme.Mono
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BkState { WAIT, READ, COPY, CHECK, DONE, FAIL }

data class BkPartRow(val part: BootPart, val state: BkState = BkState.WAIT, val frac: Float = 0f, val note: String? = null)

data class BkOutcome(val tone: Tone, val title: String, val text: String)

class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val cr get() = ctx.contentResolver
    private val prefs = app.getSharedPreferences("boot_backup", Context.MODE_PRIVATE)

    val console = LineBuffer(3000)
    val busy = MutableStateFlow<String?>(null)
    val props = MutableStateFlow<BootProps?>(null)
    val via = MutableStateFlow(Shell.via)
    val tree = MutableStateFlow<Uri?>(null)
    val parts = MutableStateFlow<List<BkPartRow>>(emptyList())
    val progress = MutableStateFlow<Float?>(null)
    val backupResult = MutableStateFlow<BkOutcome?>(null)
    val sources = MutableStateFlow<List<BackupSource>>(emptyList())
    val selected = MutableStateFlow<BackupSource?>(null)
    val plan = MutableStateFlow<RestorePlan?>(null)
    val restoreResult = MutableStateFlow<BkOutcome?>(null)
    private val picked = mutableListOf<BackupSource.Tree>()
    @Volatile private var writing = false

    init {
        viewModelScope.launch(Dispatchers.Main) {
            while (isActive) { console.flush(); delay(120) }
        }
        viewModelScope.launch(Dispatchers.IO) { BootBackup.clearWork(ctx) }
        prefs.getString("tree", null)?.let { Uri.parse(it) }?.let { if (Saf.hasPermission(cr, it, write = true)) tree.value = it }
    }

    override fun onCleared() {
        if (!writing) BootBackup.clearWork(ctx)
    }

    private fun act(id: String, onError: (String) -> Unit, block: suspend CoroutineScope.() -> Unit) {
        if (busy.value != null) return
        busy.value = id
        viewModelScope.launch {
            try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                console.add("ERROR: $msg", Kind.ERROR)
                onError(msg)
            } finally {
                progress.value = null
                busy.value = null
            }
        }
    }

    fun refresh() {
        if (busy.value != null) return
        viewModelScope.launch {
            if (!Shell.rooted) Shell.checkRoot()
            via.value = Shell.via
            props.value = BootBackup.props()
            if (Shell.rooted && busy.value == null) {
                val list = BootBackup.partitions()
                if (busy.value == null) parts.value = list.map { BkPartRow(it) }
            }
            loadSources()
        }
    }

    private suspend fun loadSources() {
        val out = mutableListOf<BackupSource>()
        Restore.findKit()?.let { out += BackupSource.Kit(it) }
        tree.value?.let { t -> out += Restore.findInTree(cr, t) }
        picked.forEach { p -> if (out.none { it is BackupSource.Tree && it.dir == p.dir }) out += p }
        sources.value = out
        selected.value?.let { s -> if (out.none { it == s }) { selected.value = null; plan.value = null } }
    }

    fun setTree(uri: Uri) {
        Saf.persist(cr, uri, write = true)
        prefs.edit().putString("tree", uri.toString()).apply()
        tree.value = uri
        console.add("backup folder: ${Saf.displayPath(uri)}", Kind.DIM)
        viewModelScope.launch { loadSources() }
    }

    fun addRestoreFolder(uri: Uri) {
        Saf.persist(cr, uri, write = false)
        viewModelScope.launch {
            val found = Restore.findInTree(cr, uri)
            if (found.isEmpty()) {
                console.add("no backup in ${Saf.displayPath(uri)} (needs ${BootBackup.SUMS}, or O3P-backup-* folders)", Kind.WARN)
                restoreResult.value = BkOutcome(Tone.WARN, "No backup in that folder", "Pick a folder that has ${BootBackup.SUMS} and the .img files, or a folder with O3P-backup-* folders in it.")
                return@launch
            }
            found.reversed().forEach { f -> picked.removeAll { it.dir == f.dir }; picked.add(0, f) }
            loadSources()
            if (found.size == 1) checkSource(found[0])
        }
    }

    // ---------------------------------------------------------------- save

    fun backup() = act("backup", { backupResult.value = BkOutcome(Tone.ERR, "Backup stopped", it) }) {
        val t = tree.value ?: error("choose a folder first")
        if (!Shell.rooted) error("root is needed")
        backupResult.value = null
        plan.value = null
        selected.value = null
        val p = BootBackup.props().also { props.value = it }
        val list = BootBackup.partitions()
        if (list.isEmpty()) error("no boot partitions found under /dev/block/by-name")
        parts.value = list.map { BkPartRow(it) }
        val total = list.sumOf { it.size }
        val work = BootBackup.resetWork(ctx)
        try {
            val need = list.maxOf { it.size } + (32L shl 20)
            if (work.usableSpace in 1 until need) error("not enough free space for the temp copy (${mb(need)} needed)")
            @Suppress("DEPRECATION")
            val free = if (Saf.isPrimary(t)) Environment.getExternalStorageDirectory().usableSpace else 0L
            if (free in 1 until total + (64L shl 20)) error("not enough free space (${mb(total)} needed)")
            val magisk = BootBackup.magiskVersion()
            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
            val dir = withContext(Dispatchers.IO) { Saf.createDir(cr, Saf.rootDoc(t), BootBackup.PREFIX + BootBackup.safeName(p.firmware) + "-" + stamp) }
            val dirName = withContext(Dispatchers.IO) { Saf.name(cr, dir) } ?: "?"
            val where = Saf.displayPath(t) + "/" + dirName
            console.add("== boot backup · ${p.firmware} · slot ${p.slot}", Kind.HEADER)
            console.add("${list.size} partitions, ${mb(total)} → $where", Kind.DIM)
            progress.value = 0f

            val saved = mutableListOf<Pair<BootPart, String>>()
            val failed = mutableListOf<String>()
            var base = 0L
            list.forEachIndexed { i, part ->
                fun set(st: BkState, frac: Float, note: String? = null) {
                    parts.value = parts.value.toMutableList().also { it[i] = it[i].copy(state = st, frac = frac.coerceIn(0f, 1f), note = note) }
                    progress.value = ((base + part.size * frac.coerceIn(0f, 1f)) / total).toFloat()
                }
                fun frac(done: Long) = (done.toFloat() / part.size).coerceIn(0f, 1f)
                try {
                    set(BkState.READ, 0f)
                    val tmp = BootBackup.newTemp(work, part.file)
                    val rootSha = BootBackup.readPartition(part, tmp) { set(BkState.READ, frac(it) / 3f) }.getOrThrow()
                    if (tmp.length() != part.size) error("read ${tmp.length()} of ${part.size} bytes")
                    set(BkState.COPY, 1f / 3)
                    val sha = withContext(Dispatchers.IO) {
                        val doc = Saf.createFile(cr, dir, part.file)
                        val copied = (cr.openOutputStream(doc, "w") ?: error("cannot write ${part.file}")).use { o ->
                            tmp.inputStream().use { i -> BootBackup.copyHash(i, o) { set(BkState.COPY, 1f / 3 + frac(it) / 3f) } }
                        }
                        tmp.delete()
                        if (copied.first != rootSha) error("copy differs from the partition")
                        set(BkState.CHECK, 2f / 3)
                        val back = (cr.openInputStream(doc) ?: error("cannot read ${part.file} back")).use { i ->
                            BootBackup.copyHash(i, null) { set(BkState.CHECK, 2f / 3 + frac(it) / 3f) }
                        }
                        if (back.first != rootSha || back.second != part.size) error("saved file does not read back the same")
                        rootSha
                    }
                    saved += part to sha
                    set(BkState.DONE, 1f)
                    console.add("${part.name}: saved + checked · ${mb(part.size)} · ${sha.take(16)}…", Kind.OK)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed += part.name
                    set(BkState.FAIL, 1f, e.message)
                    console.add("${part.name}: FAILED - ${e.message}", Kind.ERROR)
                }
                base += part.size
            }

            withContext(Dispatchers.IO) {
                if (saved.isNotEmpty()) Saf.writeText(cr, Saf.createFile(cr, dir, BootBackup.SUMS), BootBackup.sumsText(saved.map { it.first.file to it.second }))
                Saf.writeText(cr, Saf.createFile(cr, dir, BootBackup.INFO), infoJson(p, magisk, saved, failed))
            }
            console.add("${BootBackup.SUMS} + ${BootBackup.INFO} written", Kind.DIM)
            backupResult.value = if (failed.isEmpty()) BkOutcome(Tone.OK, "Backup saved", "${saved.size} partitions in $where. Copy the folder off the device too.")
            else BkOutcome(Tone.ERR, "Backup has problems", "${failed.size} of ${list.size} failed: ${failed.joinToString()}. The rest is in $where.")
            console.add(if (failed.isEmpty()) "RESULT: OK - ${saved.size} partitions saved" else "RESULT: PROBLEM - failed: ${failed.joinToString()}", if (failed.isEmpty()) Kind.OK else Kind.ERROR)
        } finally {
            BootBackup.clearWork(ctx)
            loadSources()
        }
    }

    private fun infoJson(p: BootProps, magisk: String?, saved: List<Pair<BootPart, String>>, failed: List<String>): String {
        val o = JSONObject()
        o.put("format", BootBackup.FORMAT)
        o.put("version", 1)
        o.put("app", "O3P Tools ${BuildConfig.VERSION_NAME}")
        o.put("date", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date()))
        o.put("model", p.model)
        o.put("firmware", p.firmware)
        o.put("fingerprint", p.fingerprint)
        o.put("slot", p.slot)
        o.put("verifiedBootState", p.verifiedBoot)
        o.put("magisk", magisk ?: JSONObject.NULL)
        o.put("rootVia", Shell.via.label)
        o.put("complete", failed.isEmpty())
        o.put("partitions", JSONArray().apply {
            saved.forEach { (part, sha) -> put(JSONObject().put("name", part.name).put("file", part.file).put("size", part.size).put("sha256", sha)) }
        })
        o.put("failed", JSONArray(failed))
        return o.toString(2) + "\n"
    }

    // ---------------------------------------------------------------- restore

    fun checkSource(src: BackupSource) = act("check", { restoreResult.value = BkOutcome(Tone.ERR, "Check stopped", it) }) {
        selected.value = src
        plan.value = null
        restoreResult.value = null
        val work = BootBackup.resetWork(ctx)
        console.add("== check ${src.label} (${src.where})", Kind.HEADER)
        val p = Restore.prepare(cr, src, work)
        plan.value = p
        p.checks.forEach { c ->
            val mark = when (c.state) { CheckState.PASS -> "PASS"; CheckState.FAIL -> "FAIL"; CheckState.INFO -> "INFO" }
            console.add("$mark ${c.label}: ${c.detail}", when (c.state) { CheckState.PASS -> Kind.OK; CheckState.FAIL -> Kind.ERROR; CheckState.INFO -> Kind.NORMAL })
        }
        console.add(
            when { p.same -> "nothing to write: ${p.target} already matches"; p.ready -> "all checks passed, ${p.target} can be restored"; else -> "STOP: a check failed, nothing can be written" },
            when { p.ready -> Kind.OK; p.same -> Kind.WARN; else -> Kind.ERROR },
        )
    }

    fun restore() = act("restore", { restoreResult.value = BkOutcome(Tone.ERR, "Restore stopped", it) }) {
        val p = plan.value ?: error("check a backup first")
        if (!p.ready) error("checks did not pass")
        if (!Shell.rooted) error("root is needed")
        if (p.image?.isFile != true) error("the checked image is gone, check the backup again")
        val work = BootBackup.workDir(ctx)
        val before = BootBackup.newTemp(work, "before-${p.target}.img")
        restoreResult.value = null
        console.add("== restore ${p.target} from ${p.source.label}", Kind.HEADER)
        console.add("$ su: check again, save current ${p.target}, write, read back", Kind.CMD)
        console.live.value = true
        val lines = mutableListOf<String>()
        writing = true
        val code = try {
            withContext(NonCancellable) { Shell.stream(Restore.script(p, before), true) { lines += it; console.add(it, classify(it)) } }
        } finally {
            writing = false
            console.live.value = false
        }
        console.add("exit code $code", if (code == 0) Kind.DIM else Kind.ERROR)
        var kept: String? = null
        if (code in listOf(0, 10, 11) && before.length() == p.size) {
            val rel = "O3PTools/${p.target}-before-restore-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.img"
            Storage.copyIn(ctx, listOf(before to rel))
                .onSuccess { kept = "Download/$rel"; console.add("previous image kept: Download/$rel", Kind.DIM) }
                .onFailure { console.add("could not keep the previous image: ${it.message}", Kind.WARN) }
        }
        val last = lines.lastOrNull { it.startsWith("RESULT:") || it.startsWith("STOPPED:") }.orEmpty()
        val keptText = kept?.let { " The image that was on the partition before is in $it." } ?: ""
        restoreResult.value = when (code) {
            0 -> BkOutcome(Tone.OK, "${p.target} restored", "Written and read back: it matches the backup. Restart the device to use it.$keptText")
            2 -> BkOutcome(Tone.WARN, "Nothing was written", last.removePrefix("STOPPED:").trim().ifBlank { "A check failed at write time." })
            10 -> BkOutcome(Tone.ERR, "PROBLEM: write failed", "The read-back did not match, so the previous image was written back and checked. The partition is as before.$keptText")
            11 -> BkOutcome(Tone.ERR, "PROBLEM: do not restart", "The write and the put-back did not check out. Do not restart. Recover with fastboot and your backup.$keptText")
            else -> BkOutcome(Tone.ERR, "Unclear result (exit $code)", "Read the output before restarting. If unsure, do not restart and ask for help.$keptText")
        }
        plan.value = null
        if (code != 11) BootBackup.clearWork(ctx)
    }

    // ---------------------------------------------------------------- log

    fun saveLog() = viewModelScope.launch {
        val r = if (Storage.canUse()) Storage.writeText(ctx, "O3PTools/boot-backup-log.txt", console.text()) else Result.failure(Exception("no file access"))
        console.add(r.fold({ "log saved: $it" }, { "could not save the log: ${it.message}" }), Kind.DIM)
    }

    fun shareLog() = viewModelScope.launch {
        val uri = withContext(Dispatchers.IO) {
            val f = File(File(ctx.cacheDir, "share").apply { mkdirs() }, "boot-backup-log.txt")
            f.writeText(console.text())
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        }
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { ctx.startActivity(Intent.createChooser(send, "Share log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

private fun mb(bytes: Long): String = when {
    bytes >= 1 shl 20 -> "%.0f MB".format(Locale.US, bytes / 1048576.0)
    else -> "${bytes / 1024} KB"
}

private sealed class BackupAsk {
    data object Save : BackupAsk()
    data object Restore : BackupAsk()
}

@Composable
fun BackupScreen(wide: Boolean) {
    val vm: BackupViewModel = viewModel()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val props by vm.props.collectAsStateWithLifecycle()
    val via by vm.via.collectAsStateWithLifecycle()
    val tree by vm.tree.collectAsStateWithLifecycle()
    val parts by vm.parts.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val backupResult by vm.backupResult.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val restoreResult by vm.restoreResult.collectAsStateWithLifecycle()
    val x = LocalExtra.current
    val scroll = rememberScrollState()
    var ask by remember { mutableStateOf<BackupAsk?>(null) }
    val idle = busy == null
    val rooted = via != RootVia.NONE
    val slot = props?.slot.orEmpty()
    val target = "init_boot$slot"
    val pickSave = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::setTree) }
    val pickRestore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::addRestoreFolder) }

    LaunchedEffect(Unit) { vm.refresh() }

    TwoPane(wide, scroll, left = {
        AppCard(Modifier.padding(top = 0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LeadIcon(Icons.Rounded.Save, Tone.PRIMARY)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Boot backup", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    MonoText(props?.firmware ?: "…")
                }
            }
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ToneChip("Slot ${slot.ifBlank { "?" }}", Tone.PRIMARY)
                props?.verifiedBoot?.ifBlank { null }?.let { ToneChip("Boot $it", Tone.NEUTRAL) }
                ToneChip(if (rooted) via.label else "No root", if (rooted) Tone.OK else Tone.WARN, if (rooted) null else Icons.Rounded.Lock)
            }
        }
        if (!rooted) Banner(Tone.WARN, Icons.Rounded.Lock, "Needs root",
            "Reading and writing boot partitions needs root (Magisk or AYN's root service). Without root, use step 2 on the Root page.")

        SectionTitle("Save a backup")
        AppCard {
            FitRow(
                control = { BusyButton(if (tree == null) "Choose" else "Change", Icons.Rounded.FolderOpen, { pickSave.launch(null) }, enabled = idle, style = "tonal") },
                controlWidth = 130.dp,
                lead = { LeadIcon(Icons.Rounded.Folder) },
            ) {
                Text("Folder", fontWeight = FontWeight.Medium)
                Text(tree?.let { Saf.displayPath(it) } ?: "Not chosen yet", fontSize = 12.sp, lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (parts.isNotEmpty()) {
                Text(
                    "${parts.size} partitions · ${mb(parts.sumOf { it.part.size })}", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
                )
                PartList(parts)
            }
            progress?.let { p ->
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(4.dp)))
            }
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BusyButton("Save backup", Icons.Rounded.Save, { ask = BackupAsk.Save }, busy = busy == "backup",
                    enabled = idle && rooted && tree != null && parts.isNotEmpty())
            }
            Text("Makes a new folder O3P-backup-<firmware>-<date> with the images, ${BootBackup.SUMS} and ${BootBackup.INFO}.",
                fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        backupResult?.let { BkOutcomeBanner(it) }

        SectionTitle("Restore init_boot")
        AppCard(border = x.err.copy(alpha = 0.4f)) {
            Row {
                LeadIcon(Icons.Rounded.RestartAlt, Tone.ERR)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Restore $target", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("Writes init_boot of the active slot only. Every check must pass first.", fontSize = 12.5.sp, lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (sources.isEmpty()) Text("No backup found yet. Save one above, or open a backup folder.", fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
            sources.forEach { src ->
                SourceRow(src, selected == src, busy) { vm.checkSource(src) }
            }
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BusyButton("Open backup folder", Icons.Rounded.FolderOpen, { pickRestore.launch(null) }, enabled = idle, style = "outline")
                BusyButton("Look again", Icons.Rounded.Refresh, { vm.refresh() }, enabled = idle, style = "text")
            }
            plan?.let { p ->
                ChecksList(p)
                FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BusyButton("Restore ${p.target}", Icons.Rounded.RestartAlt, { ask = BackupAsk.Restore }, busy = busy == "restore",
                        enabled = idle && rooted && p.ready, danger = true)
                }
                if (p.same) Text("The partition already holds this image.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
        restoreResult?.let { BkOutcomeBanner(it) }
    }, right = { fill ->
        Console(
            vm.console, "Boot backup output", modifier = if (fill) Modifier.weight(1f) else Modifier, height = if (fill) null else 280.dp,
            onSave = { vm.saveLog() }, onShare = { vm.shareLog() },
        )
    })

    val close = { ask = null }
    when (ask) {
        BackupAsk.Save -> RiskDialog(
            title = "Save a boot backup?",
            body = listOf(
                "Reads ${BootBackup.NAMES.joinToString()} of both slots as root and saves them with checksums in a new folder in ${tree?.let { Saf.displayPath(it) } ?: "the chosen folder"}. Nothing on the device is changed.",
                "About ${mb(parts.sumOf { it.part.size })}. Keep a copy off the device.",
            ),
            confirm = "Save", onConfirm = { vm.backup() }, onDismiss = close,
        )
        BackupAsk.Restore -> plan?.let { p ->
            RiskDialog(
                title = "Restore ${p.target}?",
                body = listOf(
                    "Writes ${p.target}.img from ${p.source.where} to ${p.target}, the active slot. No other partition is touched.",
                    "The current ${p.target} is saved first. After writing, the partition is read back and compared; if it does not match, the saved copy is written back.",
                    "If the backup is the stock image, root and Magisk modules are gone after a restart.",
                ),
                confirm = "Restore", danger = true,
                extraChecks = listOf(
                    "This backup is from this device.",
                    "I know how to recover (fastboot) if the device does not start.",
                ),
                onConfirm = { vm.restore() }, onDismiss = close,
            )
        }
        null -> Unit
    }
}

@Composable
private fun BkOutcomeBanner(o: BkOutcome) {
    val icon = when (o.tone) { Tone.OK -> Icons.Rounded.CheckCircle; Tone.ERR -> Icons.Rounded.Cancel; else -> Icons.Rounded.Warning }
    Banner(o.tone, icon, o.title, o.text)
}

@Composable
private fun PartList(rows: List<BkPartRow>) {
    val x = LocalExtra.current
    Column(Modifier.padding(top = 4.dp)) {
        rows.forEach { r ->
            val (label, tone) = when (r.state) {
                BkState.WAIT -> "Waiting" to Tone.NEUTRAL
                BkState.READ -> "Reading" to Tone.PRIMARY
                BkState.COPY -> "Copying" to Tone.PRIMARY
                BkState.CHECK -> "Checking" to Tone.PRIMARY
                BkState.DONE -> "Saved" to Tone.OK
                BkState.FAIL -> "Failed" to Tone.ERR
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.part.name, fontFamily = Mono, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(mb(r.part.size) + (r.note?.let { " · $it" } ?: ""), fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = if (r.state == BkState.FAIL) x.err else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(8.dp))
                ToneChip(label, tone)
            }
            if (r.state == BkState.READ || r.state == BkState.COPY || r.state == BkState.CHECK) {
                LinearProgressIndicator(progress = { r.frac }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp).clip(RoundedCornerShape(2.dp)))
            }
        }
    }
}

@Composable
private fun SourceRow(src: BackupSource, selected: Boolean, busy: String?, onCheck: () -> Unit) {
    val x = LocalExtra.current
    Surface(
        Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp),
        color = if (selected) x.surf2 else x.surf1,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else x.outlineV),
    ) {
        Column(Modifier.padding(10.dp)) {
            FitRow(
                control = {
                    BusyButton(if (selected) "Check again" else "Check", Icons.Rounded.Search, onCheck,
                        busy = busy == "check" && selected, enabled = busy == null, style = if (selected) "tonal" else "outline")
                },
                controlWidth = 150.dp,
                lead = { LeadIcon(if (src is BackupSource.Kit) Icons.Rounded.Inventory2 else Icons.Rounded.Folder, if (selected) Tone.PRIMARY else Tone.NEUTRAL) },
            ) {
                Text(src.label, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(src.where, fontSize = 11.5.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ChecksList(p: RestorePlan) {
    val x = LocalExtra.current
    val hard = p.checks.filter { it.state != CheckState.INFO }
    val passed = hard.count { it.state == CheckState.PASS }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Checks", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        ToneChip("$passed of ${hard.size} passed", if (p.passed) Tone.OK else Tone.ERR)
    }
    p.checks.forEach { c ->
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val (icon, tint) = when (c.state) {
                CheckState.PASS -> Icons.Rounded.CheckCircle to x.ok
                CheckState.FAIL -> Icons.Rounded.Cancel to x.err
                CheckState.INFO -> Icons.Rounded.Info to MaterialTheme.colorScheme.secondary
            }
            Icon(icon, null, Modifier.padding(top = 1.dp).size(18.dp), tint = tint)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.label, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                if (c.detail.isNotBlank()) MonoText(c.detail)
            }
        }
    }
}
