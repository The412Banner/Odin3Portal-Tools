package com.the412banner.odin3tools.core

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class NpuState { RUNNING, OFF, ABSENT, UNKNOWN }
enum class ModuleState { NONE, ON, DISABLED, REMOVING, UNKNOWN }

/** How long after boot the Magisk module may still be about to start the NPU (boot_completed + 10 s + load, with margin). */
const val BOOT_START_WINDOW_MS = 180_000L

data class DeviceStatus(
    val model: String = Build.MODEL,
    val soc: String = Build.SOC_MODEL,
    val firmware: String = Build.DISPLAY,
    val kernel: String = System.getProperty("os.version") ?: "",
    val rooted: Boolean = false,
    val rootVia: RootVia = RootVia.NONE,
    val magiskActive: Boolean = false,
    val magiskAppCode: Long? = null,
    val magiskVersion: String? = null,
    val magiskApp: String? = null,
    val slot: String = "",
    val verifiedBoot: String = "",
    val selinux: String = "",
    val npu: NpuState = NpuState.UNKNOWN,
    val module: ModuleState = ModuleState.UNKNOWN,
    /** The NPU kernel module is loaded (it cannot be unloaded until a restart). With the NPU off, it was turned off in the app. */
    val npuModLoaded: Boolean = false,
    val moduleLog: String? = null,
    val fileAccess: Boolean = false,
    val kit: KitFiles = KitFiles(),
    val loaded: Boolean = false,
) {
    val socOk get() = soc == Tools.SOC_OK
    val kernelOk get() = kernel in Tools.npu.kernels
    val npuSupported get() = socOk && kernelOk
    /**
     * The Magisk module will start the NPU soon: it is on, the NPU has not come up yet, and the device booted less than
     * [BOOT_START_WINDOW_MS] ago (the module waits for boot_completed, then 10 s). The app checks again until it is up.
     */
    val npuBootPending get() = loaded && npuSupported && module == ModuleState.ON && npu != NpuState.RUNNING && !npuModLoaded &&
        android.os.SystemClock.elapsedRealtime() < BOOT_START_WINDOW_MS
    val isOdinPortal get() = model.equals("Odin3 Portal", ignoreCase = true)
    val isOdin3 get() = model.equals("Odin3", ignoreCase = true)
    val isOdin2Portal get() = model.equals("Odin2 Portal", ignoreCase = true)
    val isKnownDevice get() = isOdinPortal || isOdin3 || isOdin2Portal
    val deviceName get() = when { isOdinPortal -> "AYN Odin 3 Portal"; isOdin3 -> "AYN Odin 3"; isOdin2Portal -> "AYN Odin 2 Portal"; else -> model }
    val firmwareTested get() = (listOf(Tools.FIRMWARE_TESTED, Tools.FIRMWARE_TESTED_ODIN3) + Tools.FIRMWARE_TESTED_ODIN2P).any { firmware == it || firmware.startsWith(it + "_") }
    val slotLetter get() = slot.removePrefix("_").ifBlank { "?" }
    /** Magisk runs but gives no pop-up (31.1+, or its app was removed): the app must be allowed ahead of time. */
    val magiskNoPrompt get() = magiskActive && (magiskAppCode == null || magiskAppCode >= Magisk.NO_PROMPT_CODE)
    /** The boot backup was made on other firmware than the device runs now (an AYN update happened since). */
    val firmwareChanged get() = kit.backup && kit.backupFirmware != null && kit.backupFirmware != firmware
    /** The last restore came after the last flash and left init_boot stock. */
    val stockRestored get() = kit.restoreResult != null && kit.restoreTime > kit.flashTime &&
        (kit.restoreResult.startsWith("RESULT: OK") || kit.restoreResult.contains("already is stock"))
}

/** "Odin3Portal_V1.0.0.259_20261202_175755_user" -> "V1.0.0.259". */
fun shortFirmware(f: String?): String = f?.let { Regex("""V\d+(\.\d+)+""").find(it)?.value ?: it } ?: "?"

/** What the root kit left in Download/RetroidRoot (null = could not read). */
data class KitFiles(
    val readable: Boolean = false,
    val deviceInfo: Boolean = false,
    val backup: Boolean = false,
    val patched: String? = null,
    val flashResult: String? = null,
    val rootCheckMagisk: Boolean = false,
    val restoreResult: String? = null,
    val allowResult: String? = null,
    /** Firmware the boot backup was made on (first "firmware:" line of boot-backup/info.txt). */
    val backupFirmware: String? = null,
    val restoreTime: Long = 0,
    val flashTime: Long = 0,
)

object StatusLoader {
    suspend fun load(ctx: Context): DeviceStatus = withContext(Dispatchers.IO) {
        val root = Shell.checkRoot()
        val propScript = "for p in ro.boot.slot_suffix ro.boot.verifiedbootstate; do echo \"\$p=\$(getprop \$p)\"; done"
        val propLines: List<String> =
            if (root) Shell.su("$propScript; echo selinux=\$(getenforce)").lines else Shell.sh(propScript).lines
        val props: Map<String, String> = propLines.associate { it.substringBefore('=') to it.substringAfter('=', "") }

        val magisk = if (root) Shell.su("magisk -v 2>/dev/null").out.trim().substringBefore(':').ifBlank { null } else null
        val magiskApp = runCatching {
            ctx.packageManager.getPackageInfo(Magisk.PKG, 0).versionName
        }.getOrNull()

        DeviceStatus(
            rooted = root,
            rootVia = Shell.via,
            magiskActive = magisk != null || Magisk.active(),
            magiskAppCode = Magisk.versionCode(ctx),
            magiskVersion = magisk,
            magiskApp = magiskApp,
            slot = props["ro.boot.slot_suffix"].orEmpty(),
            verifiedBoot = props["ro.boot.verifiedbootstate"].orEmpty(),
            selinux = props["selinux"].orEmpty(),
            npu = npuState(root),
            module = if (root) moduleState() else ModuleState.UNKNOWN,
            npuModLoaded = root && Shell.su("grep -q '^${Tools.npu.kmodName} ' /proc/modules && echo yes").out.contains("yes"),
            moduleLog = if (root) Shell.su("tail -n 1 /data/adb/modules/${Tools.MODULE_ID}/npu.log 2>/dev/null").out.trim().ifBlank { null } else null,
            fileAccess = Storage.hasFileAccess(),
            kit = kitFiles(),
            loaded = true,
        )
    }

    suspend fun npuState(root: Boolean): NpuState {
        val script = "for r in /sys/class/remoteproc/remoteproc*; do [ \"\$(cat \$r/name 2>/dev/null)\" = ${Tools.CDSP_NAME} ] && { cat \$r/state; exit 0; }; done; echo absent"
        val out = if (root) Shell.su(script).out.trim() else directNpuState() ?: return NpuState.UNKNOWN
        return when (out.lines().lastOrNull()?.trim()) {
            "running" -> NpuState.RUNNING
            "absent" -> NpuState.ABSENT
            null, "" -> NpuState.UNKNOWN
            else -> NpuState.OFF
        }
    }

    private fun directNpuState(): String? = runCatching {
        val dirs = File("/sys/class/remoteproc").listFiles() ?: return null
        for (d in dirs) {
            if (File(d, "name").readText().trim() == Tools.CDSP_NAME) return File(d, "state").readText().trim()
        }
        "absent"
    }.getOrNull()

    suspend fun moduleState(): ModuleState {
        val d = "/data/adb/modules/${Tools.MODULE_ID}"
        val out = Shell.su("if [ -d $d ]; then if [ -f $d/remove ]; then echo REMOVING; elif [ -f $d/disable ]; then echo DISABLED; else echo ON; fi; else echo NONE; fi").out.trim()
        return when (out) {
            "ON" -> ModuleState.ON
            "DISABLED" -> ModuleState.DISABLED
            "REMOVING" -> ModuleState.REMOVING
            "NONE" -> ModuleState.NONE
            else -> ModuleState.UNKNOWN
        }
    }

    suspend fun kitFiles(): KitFiles {
        if (!Storage.canUse()) return KitFiles(readable = false)
        val info = Storage.readText("RetroidRoot/device-info.txt")
        val flash = Storage.readText("RetroidRoot/flash-result.txt")
        val check = Storage.readText("RetroidRoot/root-check.txt")
        val restore = Storage.readText("RetroidRoot/restore-result.txt")
        val allow = Storage.readText("RetroidRoot/allow-app.txt")
        val backupInfo = Storage.readText("RetroidRoot/boot-backup/info.txt")
        return KitFiles(
            readable = true,
            deviceInfo = info?.contains("===== DONE") == true,
            backup = Storage.exists("RetroidRoot/boot-backup/SHA256SUMS"),
            patched = Storage.newest("magisk_patched-", ".img"),
            flashResult = flash?.lines()?.lastOrNull { it.startsWith("RESULT:") || it.startsWith("STOPPED:") },
            rootCheckMagisk = check?.contains(":MAGISK") == true,
            restoreResult = restore?.lines()?.lastOrNull { it.startsWith("RESULT:") || it.startsWith("STOPPED:") },
            allowResult = allow?.lines()?.lastOrNull { it.startsWith("RESULT:") },
            backupFirmware = backupInfo?.lines()?.firstOrNull { it.startsWith("firmware:") }?.substringAfter(':')?.trim()?.ifBlank { null },
            restoreTime = if (restore != null) Storage.stat("RetroidRoot/restore-result.txt").mtime else 0,
            flashTime = if (flash != null) Storage.stat("RetroidRoot/flash-result.txt").mtime else 0,
        )
    }
}
