package com.the412banner.odin3tools.core

import android.content.Context
import android.content.res.AssetManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

/**
 * The NPU tool for one device: its kernel module, the kernels it was tested on, the Magisk module and file names.
 * Odin 3 / Odin 3 Portal: Nexagon module (npu/). Odin 2 Portal: own npu_enable module (npu-odin2/).
 */
data class NpuProfile(
    val device: String, val soc: String, val kernels: List<String>, val hexagon: String,
    val koPath: String, val koSha256: String, val kmodName: String, val logTag: String,
    val moduleId: String, val moduleZip: String, val onScript: String, val settingsDir: String,
    val downloadDir: String, val rpcNode: String,
) {
    val supportsBoot get() = moduleZip.isNotEmpty()
    val koName get() = koPath.substringAfterLast('/')
}

/** The bundled tool files (from the repo's root/, npu/ and npu-odin2/ folders) and the facts they were tested with. */
object Tools {
    val ODIN3_NPU = NpuProfile(
        "Odin 3", "CQ8725S", listOf("6.6.87-android15-8-maybe-dirty-4k"), "Hexagon V79",
        "npu/prebuilt/enable_cdsp_own.ko", "a06279d165713227cb8ee0e36967ccb83309278d814de34979953e5253815c1c",
        "enable_cdsp_kcfi", "enable_cdsp", "odinnpu", "odinnpu-magisk-v1.0.0.zip", "npu/magisk/npu-on.sh", "npu/settings",
        "OdinNPU", "/dev/fastrpc-cdsp",
    )
    /** Tested 2026-12-13 on firmware Odin2Portal_V1.0.0.338 (kernel g94ea6c79c823): NPU running, V73, npu_check OK. */
    val ODIN2P_NPU = NpuProfile(
        "Odin 2 Portal", "QCS8550", listOf("5.15.123-android13-8-g94ea6c79c823"), "Hexagon V73",
        "npu-odin2/prebuilt/npu_enable.ko", "8b7525e3c3e489db8057a58c3e152e560e540d110ebf8b0e07ce7886532d3b61",
        "npu_enable", "npu_enable", "o2pnpu", "o2pnpu-magisk-v1.0.0.zip", "npu-odin2/magisk/npu-on.sh", "npu-odin2/settings",
        "Odin2NPU", "/dev/adsprpc-smd",
    )
    private const val EV473 = "Odin2Portal_EV1.0.0.473_20261022_115810_user"
    private val ODIN2P_EV473_NPU = ODIN2P_NPU.copy(
        kernels = listOf("5.15.123-android13-8-ge2422800e10a-dirty"),
        koPath = "npu-odin2/ev473/prebuilt/npu_enable.ko",
        koSha256 = "3aebc2458bab9d1212b288fd152f7e3ece433cb2e066c36c76b0bdbc3772e1cf",
        logTag = "odin473",
        moduleZip = "", // Temporary only. Never install the .338 boot module here.
        onScript = "npu-odin2/ev473/settings/npu-on.sh",
        settingsDir = "npu-odin2/ev473/settings",
        downloadDir = "Odin2NPU473",
    )

    // DeviceStatus also checks the exact kernel before enabling activation.
    val npu: NpuProfile = when {
        Build.SOC_MODEL != ODIN2P_NPU.soc -> ODIN3_NPU
        Build.MODEL == "Odin2 Portal" && Build.DISPLAY == EV473 -> ODIN2P_EV473_NPU
        else -> ODIN2P_NPU
    }
    val SOC_OK get() = npu.soc
    val KERNEL_OK get() = npu.kernels.first()
    val KO_NAME get() = npu.koName
    val DL_DIR get() = npu.downloadDir
    val RPC_NODE get() = npu.rpcNode
    const val FIRMWARE_TESTED = "Odin3Portal_V1.0.0.259_20261202"
    /** Regular Odin 3 firmware a user tested the root kit and NPU module on (issue #2). */
    const val FIRMWARE_TESTED_ODIN3 = "Odin3_V1.0.0.187_20260616"
    /** Odin 2 Portal firmwares the root kit and the firmware update help were tested on (real AYN update .130 -> .338, 2026-12-12). */
    val FIRMWARE_TESTED_ODIN2P = listOf("Odin2Portal_V1.0.0.130_20250312", "Odin2Portal_V1.0.0.338_20260319")
    val KO_SHA256 get() = npu.koSha256
    val MODULE_ID get() = npu.moduleId
    val MODULE_ZIP get() = npu.moduleZip
    const val CDSP_NAME = "32300000.remoteproc-cdsp"
    const val DEFAULT_LIB_PATH = "/vendor/dsp/cdsp;/vendor/lib/rfsa/adsp;/vendor/dsp"
    const val REPO = "The412Banner/Odin3Portal-Tools"

    lateinit var dir: File
        private set

    val ko get() = File(dir, npu.koPath)
    val npuPing get() = File(dir, "npu/prebuilt/npu_ping")
    val npuCheck get() = File(dir, "bin/npu_check")
    val npuCheckUnsigned get() = File(dir, "bin/npu_check_unsigned")
    val npuOnScript get() = File(dir, npu.onScript)
    val moduleZip get() = File(dir, "${npu.settingsDir.substringBefore('/')}/${npu.moduleZip}")
    val rootKitDir get() = File(dir, "root")
    val npuSettingsDir get() = File(dir, npu.settingsDir)

    /** Copies assets/tools to filesDir/tools once per installed APK build. */
    fun extract(ctx: Context) {
        dir = File(ctx.filesDir, "tools")
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        val want = "${info.longVersionCode}:${info.lastUpdateTime}"
        val stamp = File(dir, ".stamp")
        if (stamp.exists() && stamp.readText() == want && ko.exists()) return
        dir.deleteRecursively()
        copyAsset(ctx.assets, "tools", dir)
        dir.walkTopDown().filter { it.isFile }.forEach { f ->
            f.setReadable(true, false)
            if (f.name.endsWith(".sh") || f.parentFile?.name == "bin" || f.name == "npu_ping") f.setExecutable(true, false)
        }
        dir.walkTopDown().filter { it.isDirectory }.forEach { it.setExecutable(true, false); it.setReadable(true, false) }
        stamp.writeText(want)
    }

    private fun copyAsset(am: AssetManager, path: String, dst: File) {
        val kids = am.list(path) ?: emptyArray()
        if (kids.isEmpty()) {
            dst.parentFile?.mkdirs()
            am.open(path).use { i -> dst.outputStream().use { i.copyTo(it) } }
        } else {
            dst.mkdirs()
            kids.forEach { copyAsset(am, "$path/$it", File(dst, it)) }
        }
    }

    fun hasCheckTools() = npuCheck.exists() && npuCheckUnsigned.exists()

    /**
     * Shell command that runs [f] as root from /data/local/tmp. Android's linker does not let programs in app data
     * load /vendor/lib64/libcdsprpc.so ("not accessible for the namespace"), the same file runs from /data/local/tmp.
     */
    fun rootRun(f: File, env: String = ""): String {
        val d = "/data/local/tmp/o3ptools"
        val t = "$d/${f.name}"
        return "mkdir -p $d && cp -f ${Shell.quote(f.absolutePath)} $t && chmod 755 $t && { $env $t; r=\$?; rm -f $t; rmdir $d 2>/dev/null; exit \$r; }"
    }

    fun koOk(): Boolean = ko.exists() && sha256(ko) == KO_SHA256

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
