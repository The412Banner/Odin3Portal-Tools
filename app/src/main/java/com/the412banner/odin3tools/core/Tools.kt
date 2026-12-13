package com.the412banner.odin3tools.core

import android.content.Context
import android.content.res.AssetManager
import java.io.File
import java.security.MessageDigest

/** The bundled tool files (from the repo's root/ and npu/ folders) and the facts they were tested with. */
object Tools {
    const val SOC_OK = "CQ8725S"
    const val KERNEL_OK = "6.6.87-android15-8-maybe-dirty-4k"
    const val FIRMWARE_TESTED = "Odin3Portal_V1.0.0.259_20261202"
    /** Regular Odin 3 firmware a user tested the root kit and NPU module on (issue #2). */
    const val FIRMWARE_TESTED_ODIN3 = "Odin3_V1.0.0.187_20260616"
    /** Odin 2 Portal firmwares the root kit and the firmware update help were tested on (real AYN update .130 -> .338, 2026-12-12). */
    val FIRMWARE_TESTED_ODIN2P = listOf("Odin2Portal_V1.0.0.130_20250312", "Odin2Portal_V1.0.0.338_20260319")
    const val KO_SHA256 = "a06279d165713227cb8ee0e36967ccb83309278d814de34979953e5253815c1c"
    const val MODULE_ID = "odinnpu"
    const val MODULE_ZIP = "odinnpu-magisk-v1.0.0.zip"
    const val CDSP_NAME = "32300000.remoteproc-cdsp"
    const val DEFAULT_LIB_PATH = "/vendor/dsp/cdsp;/vendor/lib/rfsa/adsp;/vendor/dsp"
    const val REPO = "The412Banner/Odin3Portal-Tools"

    lateinit var dir: File
        private set

    val ko get() = File(dir, "npu/prebuilt/enable_cdsp_own.ko")
    val npuPing get() = File(dir, "npu/prebuilt/npu_ping")
    val npuCheck get() = File(dir, "bin/npu_check")
    val npuCheckUnsigned get() = File(dir, "bin/npu_check_unsigned")
    val npuOnScript get() = File(dir, "npu/magisk/npu-on.sh")
    val moduleZip get() = File(dir, "npu/$MODULE_ZIP")
    val rootKitDir get() = File(dir, "root")
    val npuSettingsDir get() = File(dir, "npu/settings")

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
