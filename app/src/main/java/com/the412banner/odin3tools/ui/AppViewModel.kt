package com.the412banner.odin3tools.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.the412banner.odin3tools.BuildConfig
import com.the412banner.odin3tools.core.DeviceStatus
import com.the412banner.odin3tools.core.Installer
import com.the412banner.odin3tools.core.Kind
import com.the412banner.odin3tools.core.LineBuffer
import com.the412banner.odin3tools.core.Magisk
import com.the412banner.odin3tools.core.ModuleState
import com.the412banner.odin3tools.core.Net
import com.the412banner.odin3tools.core.NpuPower
import com.the412banner.odin3tools.core.NpuState
import com.the412banner.odin3tools.core.PServer
import com.the412banner.odin3tools.core.Prefs
import com.the412banner.odin3tools.core.Shell
import com.the412banner.odin3tools.core.StatusLoader
import com.the412banner.odin3tools.core.Storage
import com.the412banner.odin3tools.core.TestOptions
import com.the412banner.odin3tools.core.TestRun
import com.the412banner.odin3tools.core.Tools
import com.the412banner.odin3tools.core.Updater
import com.the412banner.odin3tools.core.classify
import com.the412banner.odin3tools.core.shortFirmware
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val DISCLAIMER_VERSION = 1

sealed class UiEvent {
    data class Snack(val message: String) : UiEvent()
    data class Open(val intent: Intent) : UiEvent()
}

/** A script the user has to pick in AYN's Settings > Advanced > Run script as Root. */
data class Handoff(val file: String, val title: String)

data class RootStep(
    val n: Int,
    val title: String,
    val desc: String,
    val base: String? = null,      // RetroidRoot/tools/<base>.sh, launcher run-<base>.sh
    val result: String? = null,    // result file relative to Download
    val marker: String? = null,    // line that marks the end of the result
    val risky: Boolean = false,
) {
    val launcher get() = base?.let { "run-$it.sh" }
}

val ROOT_STEPS = listOf(
    RootStep(1, "Device info", "Reads the device and checks the runner. Changes nothing.",
        "1-device-info", "RetroidRoot/device-info.txt", "===== DONE"),
    RootStep(2, "Back up boot partitions", "Copies the boot partitions of both slots to Download/RetroidRoot/boot-backup with checksums. Keep a copy off the device.",
        "2-backup-boot", "RetroidRoot/boot-backup/info.txt", "DONE "),
    RootStep(3, "Install Magisk and patch init_boot", "Install the official Magisk app, then in Magisk: Install > Select and Patch a File > pick the init_boot backup of the active slot. Magisk saves Download/magisk_patched-*.img."),
    RootStep(4, "Flash patched init_boot", "Checks the backup, the patched image and the partition, then writes init_boot of the active slot only and reads it back. Does not restart.",
        "3-flash-init-boot", "RetroidRoot/flash-result.txt", "===== END", risky = true),
    RootStep(5, "Restart", "Restart the device. If Magisk asks for additional setup, let it finish (one more restart)."),
    RootStep(6, "Allow this app and check", "Allows O3P Tools in Magisk (Magisk 31.1 has no root pop-up), then checks Magisk, the slot and the boot state.",
        "6-allow-app", "RetroidRoot/allow-app.txt", "===== END"),
)
val RESTORE_STEP = RootStep(0, "Restore stock init_boot", "Writes your backup of init_boot back to the active slot and checks it. Root is gone after a restart.",
    "4-restore-init-boot", "RetroidRoot/restore-result.txt", "===== END", risky = true)

enum class StepState { TODO, ACTIVE, DONE, FAILED }

/** AYN's updater on the Odin 3 / Odin 3 Portal. */
const val FOTA_PKG = "com.odin.fota"
/** Settings.ACTION_SYSTEM_UPDATE_SETTINGS is hidden from the public SDK. */
private const val SYSTEM_UPDATE_ACTION = "android.settings.SYSTEM_UPDATE_SETTINGS"

/** In-app text sizes: key to (label, font scale). The app ignores the system font size and display size. */
val TEXT_SIZES = linkedMapOf(
    "small" to ("Small" to 0.85f),
    "normal" to ("Normal" to 1.0f),
    "large" to ("Large" to 1.15f),
    "larger" to ("Larger" to 1.3f),
)

enum class LogSource(val label: String, val needsRoot: Boolean) {
    KERNEL("Kernel", true), LOGCAT("Logcat", true), MODULE("NPU module", true), ROOTKIT("Root kit", false), APP("App", false)
}

enum class TState { IDLE, RUNNING, PASS, FAIL, SKIP }

data class TestRow(
    val id: String, val title: String, val desc: String, val needsRoot: Boolean, val needsNpu: Boolean,
    val selected: Boolean = true, val state: TState = TState.IDLE, val ms: Long? = null,
)

private val KMSG_TIME = Regex("""^\[\s*[\d.]+\]\s*""")
private val BAD_WORDS = Regex("error|fail|fatal|crash|panic")

val TEST_DEFS = listOf(
    TestRow("dev", "Device and kernel", "Chip ${Tools.SOC_OK} and the tested kernel", false, false),
    TestRow("state", "NPU state", "remoteproc ${Tools.CDSP_NAME} is running", true, true),
    TestRow("node", "FastRPC device", "${Tools.RPC_NODE} exists", true, true),
    TestRow("svc", "cdsprpcd service", "vendor.cdsprpcd is running", true, true),
    TestRow("ping", "NPU ping", "Opens a stock NPU code module (npu_ping)", true, true),
    TestRow("caps", "DSP capabilities", "Hexagon version, HVX, VTCM (npu_check)", true, true),
    TestRow("unsigned", "Unsigned process", "The process type apps use (npu_check_unsigned)", true, true),
    TestRow("kmsg", "Kernel log scan", "No CDSP crash or error since boot", true, false),
    TestRow("pserver", "AYN root service", "Runs id through AYN's PServer (no Magisk needed)", false, false),
)

data class NpuDetails(val values: Map<String, Long>, val signedOpen: Int?, val unsignedEnable: Int?)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    val prefs = Prefs(app)

    val status = MutableStateFlow(DeviceStatus())
    val refreshing = MutableStateFlow(false)
    val busy = MutableStateFlow<String?>(null)
    val handoff = MutableStateFlow<Handoff?>(null)
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    val rootConsole = LineBuffer(3000)
    val npuConsole = LineBuffer(3000)
    val testConsole = LineBuffer(4000)
    val logBuffers = LogSource.values().associateWith { LineBuffer(if (it == LogSource.APP) 2000 else 6000) }
    private val appLog get() = logBuffers.getValue(LogSource.APP)

    val disclaimerOk = MutableStateFlow(prefs.disclaimerAccepted >= DISCLAIMER_VERSION)
    val theme = MutableStateFlow(prefs.theme)
    val textSize = MutableStateFlow(prefs.textSize)
    /** Root kit step to scroll to when the Root page opens (set by Home's "Step 6"). */
    val rootFocus = MutableStateFlow<Int?>(null)
    val checkUpdates = MutableStateFlow(prefs.checkUpdates)
    val update = MutableStateFlow<Updater.Check?>(null)
    val updateProgress = MutableStateFlow<Float?>(null)
    /** Newer release found by the check at app start: shown once as a dialog (Later hides it until the next start). */
    val updatePrompt = MutableStateFlow<Updater.Release?>(null)

    val magiskRelease = MutableStateFlow<Magisk.Release?>(null)
    val magiskProgress = MutableStateFlow<Float?>(null)
    val magiskFile = MutableStateFlow<File?>(null)

    val npuDetails = MutableStateFlow<NpuDetails?>(null)

    /** Read-only root checks (tests, NPU details) are confirmed once per app start. */
    val diagnosticsAcked = MutableStateFlow(false)
    fun ackDiagnostics() { diagnosticsAcked.value = true }

    val tests = MutableStateFlow(TEST_DEFS)
    val testOptions = MutableStateFlow(prefs.testOptions)
    val history = MutableStateFlow(prefs.history)
    val testProgress = MutableStateFlow(0f)
    val lastReport = MutableStateFlow<String?>(null)

    val logSource = MutableStateFlow(LogSource.APP)
    private var logJob: Job? = null
    private var actionJob: Job? = null
    private var autoDetailsTried = false

    init {
        viewModelScope.launch(Dispatchers.Main) {
            while (isActive) {
                rootConsole.flush(); npuConsole.flush(); testConsole.flush()
                logBuffers.values.forEach { it.flush() }
                delay(120)
            }
        }
        Shell.init(ctx)
        // The Quick Settings tile can switch the NPU while the app is open: read the state again, and redraw the tile after app actions.
        viewModelScope.launch { NpuPower.changed.collect { NpuPower.updateTile(ctx); refresh() } }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { Tools.extract(ctx) }.onFailure { appLog.add("tool files: ${it.message}", Kind.ERROR, 'E', "app") } }
            appLog.add("app ${BuildConfig.VERSION_NAME} start, tools rootkit ${BuildConfig.ROOTKIT_VERSION} / npu ${BuildConfig.NPU_VERSION}", tag = "app")
            refresh()
            if (checkUpdates.value) checkUpdate(manual = false)
        }
    }

    private fun snack(msg: String) { _events.tryEmit(UiEvent.Snack(msg)) }
    private fun launchIntent(intent: Intent) { _events.tryEmit(UiEvent.Open(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) }
    private fun log(msg: String, kind: Kind = Kind.NORMAL) =
        appLog.add(msg, kind, if (kind == Kind.ERROR) 'E' else if (kind == Kind.WARN) 'W' else 'I', "app")

    fun acceptDisclaimer() { prefs.disclaimerAccepted = DISCLAIMER_VERSION; disclaimerOk.value = true; log("disclaimer accepted") }
    fun setTheme(t: String) { prefs.theme = t; theme.value = t }
    fun setTextSize(t: String) { prefs.textSize = t; textSize.value = t }
    fun setCheckUpdates(v: Boolean) { prefs.checkUpdates = v; checkUpdates.value = v }

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            val s = runCatching { StatusLoader.load(ctx) }.getOrElse { status.value.copy(loaded = true) }
            status.value = s
            refreshing.value = false
            // Opened right after boot: the Magisk module starts the NPU a little later. Look again until it is up.
            if (s.npuBootPending) launch { delay(4_000); if (busy.value == null) refresh() }
            if (s.rooted && s.npu == NpuState.RUNNING && npuDetails.value == null && !autoDetailsTried && busy.value == null && Tools.hasCheckTools()) {
                autoDetailsTried = true
                readDetails()
            }
            log("status: root=${s.rootVia.label}${s.magiskVersion?.let { " (Magisk $it)" } ?: ""}, npu=${s.npu.name.lowercase()}, module=${s.module.name.lowercase()}, file access=${s.fileAccess}")
        }
    }

    /** Runs one long action at a time; [id] tells the UI which button is busy. */
    private fun action(id: String, block: suspend CoroutineScope.() -> Unit) {
        if (busy.value != null) { snack("Wait until the running task is finished"); return }
        busy.value = id
        actionJob = viewModelScope.launch {
            try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                log("$id failed: ${e.message}", Kind.ERROR); snack("Failed: ${e.message}")
            } finally {
                busy.value = null
                handoff.value = null
                refresh()
            }
        }
    }

    fun cancelAction() { actionJob?.cancel(); busy.value = null; handoff.value = null }

    // ---------------------------------------------------------------- root kit

    fun stepStates(s: DeviceStatus): Map<Int, StepState> {
        val k = s.kit
        val rooted = s.magiskActive || k.rootCheckMagisk
        val done = mapOf(
            1 to (k.deviceInfo || rooted),
            2 to (k.backup || rooted),
            3 to (k.patched != null || rooted),
            4 to (k.flashResult?.startsWith("RESULT: OK") == true || rooted),
            5 to rooted,
            6 to (rooted && s.rooted),
        )
        var activeSet = false
        return (1..6).associateWith { n ->
            when {
                done[n] == true -> StepState.DONE
                n == 4 && k.flashResult != null && !k.flashResult.startsWith("RESULT: OK") && !activeSet -> { activeSet = true; StepState.FAILED }
                !activeSet -> { activeSet = true; StepState.ACTIVE }
                else -> StepState.TODO
            }
        }
    }

    private fun rootKitFiles(): List<Pair<File, String>> {
        val d = Tools.rootKitDir
        val out = mutableListOf<Pair<File, String>>()
        d.listFiles { f -> f.name.startsWith("run-") }?.forEach { out += it to it.name }
        File(d, "RetroidRoot/tools").listFiles()?.forEach { out += it to "RetroidRoot/tools/${it.name}" }
        return out
    }

    fun runRootStep(step: RootStep) {
        // after an AYN update the old backup belongs to other firmware: never write it, and step 2 would keep it
        if (status.value.firmwareChanged && step.n in listOf(0, 2, 4)) {
            snack("Firmware changed since the backup. Tap Start over first.")
            log("step ${step.n} refused: backup firmware ${status.value.kit.backupFirmware}, device ${status.value.firmware}", Kind.WARN)
            return
        }
        runRootStepNow(step)
    }

    private fun runRootStepNow(step: RootStep) = action("step${step.n}") {
        val base = step.base ?: return@action
        runScript(
            console = rootConsole,
            files = rootKitFiles(),
            launcher = step.launcher!!,
            title = step.title,
            rootCmd = "sh ${Storage.path("RetroidRoot/tools/$base.sh")}",
            result = step.result!!,
            isEnd = { it.startsWith(step.marker!!) },
            errorFile = "RetroidRoot-launcher-error.txt",
        )
    }

    /**
     * Copies the files to Download, then runs the script: as root directly, or by handing the user to
     * AYN's Run script as Root. Either way the result file is followed and shown line by line.
     */
    private suspend fun runScript(
        console: LineBuffer, files: List<Pair<File, String>>, launcher: String, title: String,
        rootCmd: String?, result: String, isEnd: (String) -> Boolean, errorFile: String, settleMs: Long = 0,
    ) {
        if (!Storage.canUse()) { snack("Allow file access first"); return }
        console.add("copying ${files.size} files to Download", Kind.DIM)
        Storage.copyIn(ctx, files).onFailure { console.add("ERROR: ${it.message}", Kind.ERROR); return }
        val before = Storage.readText(result)?.lines()?.dropLastWhile { it.isEmpty() } ?: emptyList()
        val errBefore = Storage.stat(errorFile).mtime
        val tail = Tail(result, before, isEnd)
        log("run $title (${if (rootCmd != null && Shell.rooted) "root" else "Settings"})")
        if (rootCmd != null && Shell.rooted) {
            console.add("$ su -c $rootCmd", Kind.CMD)
            console.live.value = true
            val code = Shell.stream(rootCmd, true) { console.add(it, classify(it)) }
            tail.poll().forEach { console.add(it, classify(it)) }
            console.live.value = false
            console.add("exit code $code", if (code == 0) Kind.DIM else Kind.ERROR)
            log("$title exit $code")
            return
        }
        console.add("waiting for Download/$result", Kind.DIM)
        handoff.value = Handoff(launcher, title)
        console.live.value = true
        val deadline = System.currentTimeMillis() + 20 * 60_000
        try {
            while (System.currentTimeMillis() < deadline) {
                tail.poll().forEach { console.add(it, classify(it)) }
                if (tail.finished) break
                val err = Storage.stat(errorFile)
                if (err.exists && err.mtime > errBefore) {
                    console.add("launcher error: " + (Storage.readText(errorFile)?.trim() ?: ""), Kind.ERROR)
                    break
                }
                delay(700)
            }
            if (settleMs > 0) { delay(settleMs); tail.poll().forEach { console.add(it, classify(it)) } }
            if (!tail.finished) console.add("stopped waiting (no end marker yet)", Kind.WARN)
        } finally {
            console.live.value = false
            handoff.value = null
        }
        log("$title result read")
    }

    fun openSettings() {
        val i = Intent(Intent.ACTION_MAIN).setComponent(ComponentName("com.odin.settings", "com.ro.settings.activity.MainSettingsActivity"))
        if (i.resolveActivity(ctx.packageManager) != null) launchIntent(i) else launchIntent(Intent(android.provider.Settings.ACTION_SETTINGS))
    }

    /**
     * After an AYN update: moves the old boot backup, the old Magisk-patched images and the old step results into
     * Download/RetroidRoot/old-<firmware>-<time>, so step 2 saves the new firmware's partitions. Nothing is deleted.
     */
    fun startOver() = action("startover") {
        val s = status.value
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val dest = "RetroidRoot/old-${shortFirmware(s.kit.backupFirmware).replace(Regex("[^A-Za-z0-9._-]"), "_")}-$stamp"
        val results = listOf("boot-backup", "device-info.txt", "flash-result.txt", "root-check.txt", "restore-result.txt", "allow-app.txt")
            .map { "RetroidRoot/$it" }
        val patched = Storage.matching("magisk_patched-", ".img")
        rootConsole.add("start over: backup firmware ${s.kit.backupFirmware ?: "?"}, device ${s.firmware}", Kind.CMD)
        val moved = Storage.moveInto(ctx, results + patched, dest).getOrElse {
            rootConsole.add("ERROR: ${it.message}", Kind.ERROR); snack("Start over failed: ${it.message}"); return@action
        }
        moved.forEach { rootConsole.add("moved $it", Kind.DIM) }
        rootConsole.add("RESULT: OK - old files are in Download/$dest. Run the steps again from step 1.", Kind.NORMAL)
        log("start over: ${moved.size} items -> Download/$dest")
        rootFocus.value = 1
        snack("Old files moved to Download/$dest")
    }

    /**
     * Opens AYN's System update (com.odin.fota), or Android's own system update page.
     * AYN's activity has no DEFAULT category (Odin 2 Portal + Odin 3 Portal), so it is looked up without
     * MATCH_DEFAULT_ONLY and started by its class name; a plain implicit intent lands on Google's page.
     */
    fun openSystemUpdate() {
        val ayn = ctx.packageManager.queryIntentActivities(Intent(SYSTEM_UPDATE_ACTION).setPackage(FOTA_PKG), 0)
            .firstOrNull()?.activityInfo
        val i = if (ayn != null) Intent(SYSTEM_UPDATE_ACTION).setClassName(ayn.packageName, ayn.name) else Intent(SYSTEM_UPDATE_ACTION)
        log("open system update (${i.component?.flattenToShortString() ?: "any"})")
        launchIntent(i)
    }

    fun restart() = action("restart") {
        log("restart requested")
        Shell.su("svc power reboot || reboot")
    }

    fun requestFileAccess() = launchIntent(Storage.fileAccessIntent(ctx))

    // ---------------------------------------------------------------- Magisk

    fun loadMagiskRelease() {
        if (magiskRelease.value != null) return
        viewModelScope.launch { magiskRelease.value = Magisk.latest() }
    }

    fun downloadMagisk() = action("magisk") {
        val rel = magiskRelease.value ?: Magisk.latest().also { magiskRelease.value = it }
        if (rel == null) { snack("Could not reach GitHub"); return@action }
        val out = Magisk.apkFile(ctx, rel)
        rootConsole.add("downloading ${rel.name} from github.com/topjohnwu/Magisk", Kind.DIM)
        magiskProgress.value = 0f
        val r = Net.download(rel.url, out, rel.sha256) { magiskProgress.value = it }
        magiskProgress.value = null
        r.onSuccess {
            magiskFile.value = it
            rootConsole.add("downloaded ${rel.name}, ${it.length() / 1024} KiB" + if (rel.sha256 != null) ", sha256 matches GitHub" else "", Kind.OK)
            log("magisk ${rel.version} downloaded")
        }.onFailure {
            rootConsole.add("download failed: ${it.message}", Kind.ERROR); snack("Download failed")
        }
    }

    fun installMagisk() = action("magisk") {
        val f = magiskFile.value ?: run { snack("Download Magisk first"); return@action }
        if (!Installer.canInstall(ctx)) {
            snack("Allow this app to install apps, then tap Install again")
            launchIntent(Installer.allowInstallIntent(ctx)); return@action
        }
        rootConsole.add("installing ${f.name}", Kind.DIM)
        when (val o = Installer.install(ctx, f)) {
            is Installer.Outcome.Installed -> { rootConsole.add("Magisk app installed", Kind.OK); snack("Magisk installed") }
            is Installer.Outcome.Failed -> { rootConsole.add("install failed: ${o.message}", Kind.ERROR); snack("Install failed") }
        }
    }

    fun openMagisk() { Magisk.openIntent(ctx)?.let { launchIntent(it) } ?: snack("Magisk is not installed") }

    /** Magisk 31.1+ has no pop-up: open its Superuser tab, the app checks again when the user comes back (ON_RESUME). */
    fun openMagiskSuperuser() {
        val i = Magisk.superuserIntent(ctx) ?: run { snack("Magisk app is not installed"); return }
        log("open Magisk superuser tab")
        launchIntent(i)
        snack("Tap + and pick O3P Tools")
    }

    /** Root kit step 6 through AYN's Run script as Root: allows this app in Magisk without opening Magisk. */
    fun allowViaSettings() = runRootStep(ROOT_STEPS.first { it.n == 6 })

    fun findPatched() = action("find") {
        val p = Storage.newest("magisk_patched-", ".img")
        if (p != null) rootConsole.add("found Download/$p", Kind.OK) else rootConsole.add("no Download/magisk_patched-*.img yet", Kind.WARN)
    }

    fun grantRoot() = action("grant") {
        val ok = Shell.checkRoot()
        val s = status.value
        when {
            ok -> snack("Root: ${Shell.via.label}")
            Magisk.active() && (Magisk.versionCode(ctx) ?: 0L) >= Magisk.NO_PROMPT_CODE -> openMagiskSuperuser()
            Magisk.active() -> snack("No root: allow O3P Tools on the Magisk pop-up")
            else -> snack(if (s.magiskApp != null) "Magisk is not running yet: finish the root kit" else "Not rooted: use the root kit")
        }
    }

    // ---------------------------------------------------------------- NPU

    fun npuOn() = npuPower(true)

    /** Stops the NPU until it is turned on again or the device restarts (the module stays loaded, idle). */
    fun npuOff() = npuPower(false)

    private fun npuPower(on: Boolean) = action(if (on) "npu-on" else "npu-off") {
        prefs.npuTileAck = true // the user confirmed the risk dialog: the Quick Settings tile may switch the NPU now
        npuConsole.live.value = true
        val code = if (on) NpuPower.on(ctx) { npuConsole.add(it, if (it.startsWith("$ ")) Kind.CMD else classify(it)) }
        else NpuPower.off(ctx) { npuConsole.add(it, if (it.startsWith("$ ")) Kind.CMD else classify(it)) }
        Shell.su("dmesg | grep -i -E 'remoteproc-cdsp|${Tools.npu.logTag}' | grep -v 'avc:' | tail -n 4").lines.forEach { npuConsole.add("[kernel] $it", Kind.DIM) }
        npuConsole.live.value = false
        log("npu ${if (on) "on" else "off"}: exit $code", if (code == 0) Kind.OK else Kind.ERROR)
        snack(when {
            on && code == 0 -> "NPU is running"
            on -> "NPU did not start (see output)"
            code == 0 -> "NPU is off"
            else -> "NPU did not stop (see output)"
        })
    }

    fun setModule(on: Boolean) = action("module") {
        val d = "/data/adb/modules/${Tools.MODULE_ID}"
        val st = status.value.module
        npuConsole.live.value = true
        if (on) {
            if (st == ModuleState.REMOVING || st == ModuleState.DISABLED) {
                npuConsole.add("$ su -c rm -f $d/remove $d/disable", Kind.CMD)
                Shell.su("rm -f $d/remove $d/disable")
                npuConsole.add("module ${Tools.MODULE_ID} switched on again", Kind.OK)
            } else {
                npuConsole.add("$ su -c magisk --install-module ${Tools.MODULE_ZIP}", Kind.CMD)
                val code = Shell.stream("magisk --install-module ${Shell.quote(Tools.moduleZip.absolutePath)}", true) { npuConsole.add(it, classify(it)) }
                npuConsole.add(if (code == 0) "installed: the NPU starts about 10 s after each boot" else "install failed (exit $code)", if (code == 0) Kind.OK else Kind.ERROR)
            }
        } else {
            npuConsole.add("$ su -c touch $d/remove", Kind.CMD)
            val r = Shell.su("touch $d/remove")
            npuConsole.add(if (r.ok) "module ${Tools.MODULE_ID} is removed at the next restart" else "failed: ${r.out}", if (r.ok) Kind.OK else Kind.ERROR)
        }
        npuConsole.live.value = false
        log("npu module ${if (on) "on" else "off"}")
    }

    fun readDetails() = action("details") {
        if (!Tools.hasCheckTools()) { npuConsole.add("npu_check is not in this build", Kind.ERROR); return@action }
        npuConsole.add("$ su -c npu_check", Kind.CMD)
        val r = Shell.su(Tools.rootRun(Tools.npuCheck, "ADSP_LIBRARY_PATH=${Shell.quote(testOptions.value.libPath)}"), 30_000)
        r.lines.forEach { npuConsole.add(it, classify(it)) }
        npuDetails.value = parseDetails(r.out)
    }

    private fun parseDetails(out: String): NpuDetails {
        val values = mutableMapOf<String, Long>()
        val re = Regex("""^\s+(\w+)\s+rc=(-?\d+) value=(\d+)""")
        var signed: Int? = null
        var unsigned: Int? = null
        out.lines().forEach { l ->
            re.find(l)?.let { m -> if (m.groupValues[2] == "0") values[m.groupValues[1]] = m.groupValues[3].toLong() }
            Regex("""signed process: open=(-?\d+)""").find(l)?.let { signed = it.groupValues[1].toInt() }
            Regex("""enable=(-?\d+)""").find(l)?.let { unsigned = it.groupValues[1].toInt() }
        }
        return NpuDetails(values, signed, unsigned)
    }

    private fun npuSettingsFiles(): List<Pair<File, String>> {
        val s = Tools.npuSettingsDir
        return listOf(
            File(s, "run-npu-on.sh") to "run-npu-on.sh",
            File(s, "run-npu-check.sh") to "run-npu-check.sh",
            File(s, "npu-on.sh") to "${Tools.DL_DIR}/npu-on.sh",
            Tools.ko to "${Tools.DL_DIR}/${Tools.KO_NAME}",
            Tools.npuPing to "${Tools.DL_DIR}/npu_ping",
        )
    }

    fun npuViaSettings() = action("npu-settings") {
        val s = status.value
        if (s.npuModLoaded && s.npu != NpuState.RUNNING) {
            // The tested Settings script stops when the module is loaded but the NPU is off (turned off in the app).
            npuConsole.add("STOP: the NPU was turned off in the app and its module is still loaded; use Turn on or the Quick Settings tile", Kind.ERROR)
            snack("Use Turn on: the Settings script cannot restart the NPU")
            return@action
        }
        runScript(npuConsole, npuSettingsFiles(), "run-npu-on.sh", "Turn on NPU", null,
            "${Tools.DL_DIR}/npu-on-result.txt", { it.contains("NPU ON") || it.contains("NPU already ON") || it.contains("STOP:") },
            "${Tools.DL_DIR}-launcher-error.txt")
    }

    fun npuCheckViaSettings() = action("npu-check") {
        runScript(npuConsole, npuSettingsFiles(), "run-npu-check.sh", "NPU check", null,
            "${Tools.DL_DIR}-check.txt", { it.startsWith("kernel log (cdsp):") }, "${Tools.DL_DIR}-launcher-error.txt", settleMs = 2_000)
    }

    // ---------------------------------------------------------------- tests

    fun toggleTest(id: String) { tests.value = tests.value.map { if (it.id == id) it.copy(selected = !it.selected) else it } }
    fun selectAllTests() { tests.value = tests.value.map { it.copy(selected = true) } }
    fun setTestOptions(o: TestOptions) { testOptions.value = o; prefs.testOptions = o }

    fun runTests() = action("tests") {
        val o = testOptions.value
        val rooted = Shell.rooted
        val skipByProcess = when (o.process) { "signed" -> setOf("unsigned"); "unsigned" -> setOf("ping", "caps"); else -> emptySet() }
        tests.value = tests.value.map { it.copy(state = TState.IDLE, ms = null) }
        val list = tests.value.filter { it.selected && (rooted || !it.needsRoot) && it.id !in skipByProcess }
        if (list.isEmpty()) { snack("No check selected"); return@action }
        val c = testConsole
        val t0 = System.currentTimeMillis()
        val startIndex = c.lines.size
        c.add("== ${list.size} checks · repeat ×${o.repeat} · ${o.process} · ADSP_LIBRARY_PATH=${o.libPath}", Kind.HEADER)
        c.live.value = true
        var passed = 0
        var done = 0
        for (row in list) {
            if (o.stopOnFail && done > passed) { setTest(row.id, TState.SKIP, null); continue }
            setTest(row.id, TState.RUNNING, null)
            c.add("> ${row.title}", Kind.CMD)
            val start = System.currentTimeMillis()
            var ok = true
            repeat(o.repeat) { i ->
                val (pass, lines) = runOne(row.id, o)
                if (o.repeat == 1 || !pass || i == 0) lines.forEach { c.add("  $it", if (pass) Kind.NORMAL else Kind.ERROR) }
                if (!pass) ok = false
            }
            val ms = System.currentTimeMillis() - start
            if (ok) passed++
            done++
            setTest(row.id, if (ok) TState.PASS else TState.FAIL, ms)
            c.add("${if (ok) "PASS" else "FAIL"}  ${row.title}  $ms ms", if (ok) Kind.OK else Kind.ERROR)
            testProgress.value = done.toFloat() / list.size
        }
        c.live.value = false
        val total = System.currentTimeMillis() - t0
        c.add("== $passed of $done passed in ${"%.2f".format(total / 1000f)} s", if (passed == done) Kind.OK else Kind.WARN)
        val run = TestRun(System.currentTimeMillis(), passed, done, total)
        history.value = (listOf(run) + history.value).take(10)
        prefs.history = history.value
        log("tests $passed/$done")
        if (o.saveReport) {
            withContext(Dispatchers.Main) { c.flush() }
            val report = buildReport(c, startIndex)
            val name = "O3PTools/test-report-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
            val saved = saveText(name, report)
            lastReport.value = report
            snack("$passed/$done passed · " + (saved ?: "report not saved"))
        } else snack("$passed of $done passed")
    }

    private fun setTest(id: String, st: TState, ms: Long?) { tests.value = tests.value.map { if (it.id == id) it.copy(state = st, ms = ms) else it } }

    private fun buildReport(c: LineBuffer, from: Int): String {
        val s = status.value
        val head = "O3P Tools ${BuildConfig.VERSION_NAME} test report\n" +
            "device: ${s.model} / ${s.soc} / ${s.firmware}\nkernel: ${s.kernel}\nroot: ${s.magiskVersion ?: "no"}\n\n"
        return head + c.lines.drop(from).joinToString("\n") { "${it.time} ${it.text}" } + "\n"
    }

    private suspend fun runOne(id: String, o: TestOptions): Pair<Boolean, List<String>> {
        val lib = "ADSP_LIBRARY_PATH=${Shell.quote(o.libPath)}"
        return when (id) {
            "pserver" -> {
                val out = withContext(Dispatchers.IO) { PServer.run("id") }
                out.contains("uid=0") to listOf("PServerBinder: $out")
            }
            "dev" -> {
                val s = status.value
                (s.socOk && s.kernelOk) to listOf("model ${s.model} · chip ${s.soc} · kernel ${s.kernel}" + if (!s.kernelOk) " (tested: ${Tools.KERNEL_OK})" else "")
            }
            "state" -> {
                val st = StatusLoader.npuState(true)
                (st == NpuState.RUNNING) to listOf("${Tools.CDSP_NAME}: ${st.name.lowercase()}")
            }
            "node" -> {
                val r = Shell.su("ls -l ${Tools.RPC_NODE}")
                (r.ok && r.out.startsWith("c")) to r.lines
            }
            "svc" -> {
                val v = Shell.su("getprop init.svc.vendor.cdsprpcd").out.trim()
                (v == "running") to listOf("init.svc.vendor.cdsprpcd = ${v.ifBlank { "(not set)" }}")
            }
            "ping" -> {
                val r = Shell.su(Tools.rootRun(Tools.npuPing, lib), 30_000)
                (r.ok && r.out.contains("= 0 (0x0)")) to r.lines
            }
            "caps" -> {
                if (!Tools.hasCheckTools()) return false to listOf("npu_check is not in this build")
                val r = Shell.su(Tools.rootRun(Tools.npuCheck, lib), 30_000)
                val d = parseDetails(r.out)
                if (d.values.isNotEmpty()) npuDetails.value = d
                (r.ok && d.values.containsKey("ARCH_VER")) to r.lines
            }
            "unsigned" -> {
                if (!Tools.hasCheckTools()) return false to listOf("npu_check_unsigned is not in this build")
                val r = Shell.su(Tools.rootRun(Tools.npuCheckUnsigned, lib), 30_000)
                r.ok to r.lines
            }
            "kmsg" -> {
                // Only the lines after the NPU last came up: while it is still off at boot the drivers log
                // "cdsp part defective" / "could not obtain dsp information" (Odin 2 Portal), which is expected.
                val r = Shell.su("dmesg | awk '/remoteproc-cdsp is now up/ { n = NR } { l[NR] = \$0 } END { for (i = n + 1; i <= NR; i++) print l[i] }' | grep -i cdsp | grep -i -E 'crash|fatal|fail|error' | grep -v 'avc:' | grep -v -E 'Direct firmware load for .* failed with error -2' | tail -n 10")
                val bad = r.lines
                bad.isEmpty() to (if (bad.isEmpty()) listOf("no CDSP errors in the kernel log since the NPU started") else bad)
            }
            else -> false to listOf("unknown check")
        }
    }

    // ---------------------------------------------------------------- logs

    fun selectLog(src: LogSource) {
        if (src.needsRoot && !Shell.rooted) { snack("${src.label} needs root"); return }
        logSource.value = src
        startLogs()
    }

    fun startLogs() {
        logJob?.cancel()
        val src = logSource.value
        val buf = logBuffers.getValue(src)
        logJob = viewModelScope.launch(Dispatchers.IO) {
            buf.live.value = true
            try {
                when (src) {
                    LogSource.KERNEL -> Shell.stream("dmesg -w", true) { l ->
                        val lv = levelOf(l)
                        buf.add(l.replace(KMSG_TIME, ""), kindOf(lv), lv, "kernel")
                    }
                    LogSource.LOGCAT -> {
                        val re = Regex("""^\S+\s+(\d\d:\d\d:\d\d)\.\d+\s+\d+\s+\d+\s+([VDIWEF])\s+(.*?)\s*:\s(.*)$""")
                        Shell.stream("logcat -v threadtime -T 400", true) { l ->
                            val m = re.find(l)
                            if (m != null) {
                                val lv = m.groupValues[2][0]
                                buf.add(m.groupValues[4], kindOf(lv), lv, m.groupValues[3], m.groupValues[1])
                            } else if (l.isNotBlank() && !l.startsWith("-----")) buf.add(l, Kind.NORMAL, 'I', "")
                        }
                    }
                    LogSource.MODULE -> pollFile("/data/adb/modules/${Tools.MODULE_ID}/npu.log", buf, root = true)
                    LogSource.ROOTKIT -> pollKit(buf)
                    LogSource.APP -> Unit
                }
            } finally {
                buf.live.value = false
            }
        }
    }

    fun stopLogs() { logJob?.cancel(); logJob = null }

    private fun levelOf(l: String): Char {
        val t = l.lowercase()
        return when {
            BAD_WORDS.containsMatchIn(t) -> 'E'
            t.contains("warn") -> 'W'
            else -> 'I'
        }
    }

    private fun kindOf(lv: Char) = when (lv) { 'E', 'F' -> Kind.ERROR; 'W' -> Kind.WARN; 'D', 'V' -> Kind.DIM; else -> Kind.NORMAL }

    private suspend fun pollFile(path: String, buf: LineBuffer, root: Boolean) {
        var seen = 0
        while (true) {
            val text = Shell.run("cat ${Shell.quote(path)} 2>/dev/null", root).out
            val lines = text.lines().filter { it.isNotBlank() }
            if (lines.size < seen) seen = 0
            lines.drop(seen).forEach { buf.add(it, classify(it), levelOf(it), "npu.log") }
            seen = lines.size
            delay(2_000)
        }
    }

    private suspend fun pollKit(buf: LineBuffer) {
        val files = listOf("RetroidRoot/flash-result.txt", "RetroidRoot/restore-result.txt", "RetroidRoot/root-check.txt",
            "RetroidRoot/boot-backup/info.txt", "RetroidRoot-launcher-error.txt", "${Tools.DL_DIR}/npu-on-result.txt", "${Tools.DL_DIR}-check.txt")
        val seen = mutableMapOf<String, Pair<Long, Int>>()
        while (true) {
            if (!Storage.canUse()) { buf.add("allow file access (or root) to read the result files", Kind.WARN, 'W', "kit"); return }
            for (f in files) {
                val st = Storage.stat(f)
                if (!st.exists) continue
                val prev = seen[f]
                if (prev != null && prev.first == st.mtime) continue
                val lines = Storage.readText(f)?.lines()?.filter { it.isNotBlank() } ?: continue
                val from = if (prev == null) maxOf(0, lines.size - 30) else if (lines.size >= prev.second) prev.second else 0
                if (lines.size > from) {
                    buf.add("── Download/$f", Kind.HEADER, 'I', "kit")
                    lines.drop(from).forEach { buf.add(it, classify(it), levelOf(it), "kit") }
                }
                seen[f] = st.mtime to lines.size
            }
            delay(3_000)
        }
    }

    // ---------------------------------------------------------------- sharing, saving, updates

    /** Saves to Download/[rel] (file access or root), else to the app's own folder. Returns a readable place. */
    suspend fun saveText(rel: String, text: String): String? {
        if (Storage.canUse()) {
            Storage.writeText(ctx, rel, text).onSuccess { return "saved Download/$rel" }
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val f = File(ctx.getExternalFilesDir(null), rel.substringAfterLast('/'))
                f.writeText(text); "saved ${f.absolutePath}"
            }.getOrNull()
        }
    }

    fun save(name: String, text: String) = viewModelScope.launch {
        snack(saveText("O3PTools/$name", text) ?: "Could not save")
    }

    fun share(name: String, text: String) = viewModelScope.launch {
        val uri: Uri = withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
            val f = File(dir, name)
            f.writeText(text)
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        }
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launchIntent(Intent.createChooser(send, "Share $name"))
    }

    fun openUrl(url: String) = launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    fun checkUpdate(manual: Boolean) {
        viewModelScope.launch {
            val r = Updater.check(BuildConfig.VERSION_NAME)
            update.value = r
            if (manual && r is Updater.Check.Failed) snack("Could not reach GitHub")
            if (r is Updater.Check.Newer) {
                log("update available: ${r.release.version}")
                if (!manual) updatePrompt.value = r.release
            }
        }
    }

    fun installUpdate() = action("update") {
        val r = (update.value as? Updater.Check.Newer)?.release ?: return@action
        val url = r.apkUrl ?: return@action
        if (!Installer.canInstall(ctx)) { launchIntent(Installer.allowInstallIntent(ctx)); snack("Allow installs, then tap again"); return@action }
        updateProgress.value = 0f
        val f = File(ctx.cacheDir, "update/${r.apkName ?: "app.apk"}")
        val dl = Net.download(url, f, r.sha256) { updateProgress.value = it }
        updateProgress.value = null
        dl.onSuccess { apk ->
            updatePrompt.value = null
            when (val o = Installer.install(ctx, apk)) {
                is Installer.Outcome.Installed -> snack("Updated")
                is Installer.Outcome.Failed -> snack("Update failed: ${o.message}")
            }
        }.onFailure { snack("Download failed: ${it.message}") }
    }
}

/** Follows a result file: shows only lines that are new since the run started. */
class Tail(private val rel: String, private val before: List<String>, private val isEnd: (String) -> Boolean) {
    private var printed = 0
    var finished = false
        private set

    suspend fun poll(): List<String> {
        val now = Storage.readText(rel)?.lines()?.dropLastWhile { it.isEmpty() } ?: return emptyList()
        val fresh = when {
            now == before -> emptyList()
            now.size >= before.size && now.subList(0, before.size) == before -> now.drop(before.size)
            else -> now
        }
        val out = if (fresh.size > printed) fresh.subList(printed, fresh.size).toList() else emptyList()
        printed = maxOf(printed, fresh.size)
        if (fresh.any(isEnd)) finished = true
        return out
    }
}
