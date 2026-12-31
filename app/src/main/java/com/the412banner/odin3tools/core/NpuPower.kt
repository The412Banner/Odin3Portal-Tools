package com.the412banner.odin3tools.core

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.TileService
import com.the412banner.odin3tools.NpuTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * Turns the NPU on and off while the device runs, for the app and the Quick Settings tile.
 *
 * On: if the kernel module is not loaded yet, the bundled, device-tested npu-on.sh runs (chip, kernel and
 * checksum checks, insmod). If it is loaded already (NPU was on, then turned off here), the CDSP is started
 * again through its remoteproc `state` file, without a second insmod.
 * Off: stops cdsprpcd, then the CDSP processor (`echo stop > state`). The module cannot be unloaded (the device
 * tree points at its "okay" string), so it stays loaded but idle; a restart is the full reset.
 * Same method as npu-nova/scripts/npu-off.sh, tested there; on the Odin 3 / Odin 2 Portal it is new.
 */
object NpuPower {
    enum class Op { STARTING, STOPPING }

    /** Long-lived scope: a tap on the tile keeps running when the shade is closed and the tile service goes away. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val lock = Mutex()
    private val _op = MutableStateFlow<Op?>(null)
    /** What is running right now (null = nothing). */
    val op = _op.asStateFlow()

    private val _changed = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    /** Fires after every on/off attempt, so open screens can read the state again. */
    val changed = _changed.asSharedFlow()

    @Volatile private var rootChecked = false

    private val odin2 get() = Tools.npu === Tools.ODIN2P_NPU

    /** Chip and kernel are the tested ones for this device's NPU profile. */
    fun supported(): Boolean = Build.SOC_MODEL == Tools.SOC_OK && (System.getProperty("os.version") ?: "") in Tools.npu.kernels

    /** Makes Shell and the tool files usable when the tile runs before (or without) the app's screen. */
    suspend fun ready(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        Shell.init(ctx.applicationContext)
        runCatching { Tools.extract(ctx.applicationContext) }
        if (!Shell.rooted && !rootChecked) { rootChecked = true; Shell.checkRoot() }
        Shell.rooted
    }

    suspend fun state(): NpuState = StatusLoader.npuState(Shell.rooted)

    private val findCdsp =
        "r=; for d in /sys/class/remoteproc/remoteproc*; do [ \"\$(cat \$d/name 2>/dev/null)\" = ${Tools.CDSP_NAME} ] && r=\$d; done\n"

    private fun restartScript(): String = findCdsp +
        "[ -n \"\$r\" ] || { echo 'STOP: no NPU processor entry'; exit 1; }\n" +
        "if [ \"\$(cat \$r/state)\" != running ]; then\n" +
        "  echo 'module ${Tools.npu.kmodName} is loaded: starting the NPU again (no insmod)'\n" +
        "  echo start > \$r/state\n" +
        "  i=0; while [ \$i -lt 30 ] && [ \"\$(cat \$r/state)\" != running ]; do sleep 1; i=\$((i+1)); done\n" +
        "fi\n" +
        "st=\$(cat \$r/state); echo \"NPU state: \$st\"; [ \"\$st\" = running ] || exit 1\n" +
        "chmod 0666 ${Tools.RPC_NODE} 2>/dev/null\n" +
        (if (odin2) "setprop vendor.fastrpc.disable.cdsprpcd.daemon 0\n" else "") +
        "start vendor.cdsprpcd 2>/dev/null; sleep 1\n" +
        "echo \"NPU ON (cdsprpcd \$(getprop init.svc.vendor.cdsprpcd))\"\n"

    private fun offScript(): String = findCdsp +
        "[ -n \"\$r\" ] || { echo 'NPU not found (never turned on since boot)'; exit 0; }\n" +
        "st=\$(cat \$r/state); [ \"\$st\" = running ] || { echo \"NPU already OFF (state: \$st)\"; exit 0; }\n" +
        "stop vendor.cdsprpcd 2>/dev/null\n" +
        "echo stop > \$r/state\n" +
        "i=0; while [ \$i -lt 15 ] && [ \"\$(cat \$r/state)\" != offline ]; do sleep 1; i=\$((i+1)); done\n" +
        "st=\$(cat \$r/state); echo \"NPU state: \$st\"\n" +
        "[ \"\$st\" = offline ] || { echo \"STOP: NPU still \$st after the stop request; restart the device to turn it off\"; exit 1; }\n" +
        // Odin 2 Portal: /dev/adsprpc-smd is shared with the ADSP, put back its stock mode (as on the Nova, same chip).
        (if (odin2) "chmod 0664 ${Tools.RPC_NODE} 2>/dev/null\n" else "") +
        "echo 'NPU OFF (module stays loaded, idle until the next restart)'\n"

    /** Turns the NPU on. Returns the exit code (0 = running); [onLine] gets every output line. */
    suspend fun on(ctx: Context, onLine: (String) -> Unit = {}): Int = guarded(Op.STARTING, onLine) {
        if (!ready(ctx)) { onLine("STOP: no root"); return@guarded 1 }
        if (!supported()) { onLine("STOP: chip ${Build.SOC_MODEL} / kernel ${System.getProperty("os.version")} is not the tested one"); return@guarded 1 }
        val loaded = Shell.su("grep -q '^${Tools.npu.kmodName} ' /proc/modules && echo yes || echo no").out.trim().lines().lastOrNull() == "yes"
        if (loaded) {
            onLine("$ su -c (start CDSP through remoteproc)")
            Shell.stream(restartScript(), true, onLine)
        } else {
            if (!Tools.koOk()) { onLine("STOP: module file checksum is wrong"); return@guarded 1 }
            onLine("$ su -c sh npu-on.sh")
            Shell.stream("NPU_KO=${Shell.quote(Tools.ko.absolutePath)} NPU_LOG=/dev/stdout sh ${Shell.quote(Tools.npuOnScript.absolutePath)}", true, onLine)
        }
    }

    /** Turns the NPU off until it is turned on again or the device restarts. Returns the exit code (0 = off). */
    suspend fun off(ctx: Context, onLine: (String) -> Unit = {}): Int = guarded(Op.STOPPING, onLine) {
        if (!ready(ctx)) { onLine("STOP: no root"); return@guarded 1 }
        if (!supported()) { onLine("STOP: chip or kernel is not the tested one"); return@guarded 1 }
        onLine("$ su -c (stop cdsprpcd and the CDSP)")
        Shell.stream(offScript(), true, onLine)
    }

    private suspend fun guarded(o: Op, onLine: (String) -> Unit, block: suspend () -> Int): Int {
        if (!lock.tryLock()) { onLine("STOP: the NPU is already being switched"); return 1 }
        _op.value = o
        return try {
            withContext(Dispatchers.IO) { block() }
        } finally {
            _op.value = null
            lock.unlock()
            _changed.tryEmit(Unit)
        }
    }

    /** Asks the system to redraw the tile (it calls onStartListening if the tile is added). */
    fun updateTile(ctx: Context) {
        runCatching { TileService.requestListeningState(ctx, ComponentName(ctx, NpuTileService::class.java)) }
    }
}
