package com.the412banner.odin3tools.core.backup

import android.content.Context
import android.os.Build
import com.the412banner.odin3tools.core.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Device facts a backup is tied to. */
data class BootProps(
    val firmware: String,
    val slot: String,
    val verifiedBoot: String,
    val fingerprint: String,
    val model: String,
) {
    val slotOk get() = slot == "_a" || slot == "_b"
}

/** A boot partition with its slot suffix (e.g. init_boot_b) and size in bytes. */
data class BootPart(val name: String, val size: Long) {
    val file get() = "$name.img"
}

/** What a backup folder says about where it came from (info.json of this app, or info.txt of the root kit). */
data class BackupInfo(
    val source: String,
    val firmwares: List<String>,
    val slots: List<String>,
    val magisk: String? = null,
    val date: String? = null,
    val complete: Boolean = true,
)

object BootBackup {
    val NAMES = listOf("boot", "init_boot", "vendor_boot", "dtbo", "vbmeta")
    /** Saved too when the device has it (the root kit does the same). */
    val OPTIONAL = listOf("vendor_kernel_boot")
    const val MAGIC = "ANDROID!"
    const val SUMS = "SHA256SUMS"
    const val INFO = "info.json"
    const val KIT_INFO = "info.txt"
    const val KIT_DIR = "Download/RetroidRoot/boot-backup"
    const val FORMAT = "o3p-boot-backup"
    const val PREFIX = "O3P-backup-"
    private const val BUF = 1 shl 20

    /** Reads the boot facts with getprop (as root when available, as the app otherwise). */
    suspend fun props(): BootProps {
        val keys = listOf("ro.build.display.id", "ro.boot.slot_suffix", "ro.boot.verifiedbootstate", "ro.build.fingerprint", "ro.product.model")
        val cmd = keys.joinToString("; ") { "echo \"$it=\$(getprop $it)\"" }
        var lines = if (Shell.rooted) Shell.su(cmd).lines else emptyList()
        if (lines.none { it.startsWith("ro.build.display.id=") }) lines = Shell.sh(cmd).lines
        val m = lines.associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
        return BootProps(
            firmware = m["ro.build.display.id"].orEmpty().ifBlank { Build.DISPLAY },
            slot = m["ro.boot.slot_suffix"].orEmpty(),
            verifiedBoot = m["ro.boot.verifiedbootstate"].orEmpty(),
            fingerprint = m["ro.build.fingerprint"].orEmpty().ifBlank { Build.FINGERPRINT },
            model = m["ro.product.model"].orEmpty().ifBlank { Build.MODEL },
        )
    }

    /** Boot partitions of both slots that exist as block devices, with their sizes (root). */
    suspend fun partitions(): List<BootPart> {
        val names = (NAMES + OPTIONAL).flatMap { listOf("${it}_a", "${it}_b") }
        val cmd = "for p in ${names.joinToString(" ")}; do S=/dev/block/by-name/\$p; [ -b \$S ] && echo \"\$p \$(blockdev --getsize64 \$S)\"; done; true"
        val r = Shell.su(cmd)
        val sizes = r.lines.mapNotNull { l ->
            val p = l.trim().split(Regex("\\s+"))
            val n = p.getOrNull(1)?.toLongOrNull()
            if (p.size == 2 && n != null && n > 0) p[0] to n else null
        }.toMap()
        return names.mapNotNull { n -> sizes[n]?.let { BootPart(n, it) } }
    }

    suspend fun magiskVersion(): String? =
        if (Shell.rooted) Shell.su("magisk -v 2>/dev/null").out.trim().lines().lastOrNull()?.substringBefore(':')?.trim()?.ifBlank { null } else null

    // ---------------------------------------------------------------- temp files root writes into

    /**
     * App-owned work folder in the cache. Root only writes into files the app created here (every root command
     * checks the file exists first; toybox dd has no working conv=nocreat), so nothing ends up owned by root. Everything here is deleted after each job.
     */
    fun workDir(ctx: Context): File = File(ctx.cacheDir, "bootbackup")

    fun resetWork(ctx: Context): File {
        val d = workDir(ctx)
        d.deleteRecursively()
        d.mkdirs()
        d.setReadable(true, false); d.setWritable(true, false); d.setExecutable(true, false)
        return d
    }

    fun clearWork(ctx: Context) { workDir(ctx).deleteRecursively() }

    fun newTemp(dir: File, name: String): File = File(dir, name).apply {
        delete()
        createNewFile()
        setReadable(true, false); setWritable(true, false)
    }

    /**
     * Copies a block device into [into] (a file the app created) as root and returns the sha256 root read from the
     * block device itself. [onBytes] gets the size of the copy while it grows.
     */
    suspend fun readPartition(part: BootPart, into: File, onBytes: (Long) -> Unit): Result<String> = coroutineScope {
        val s = "/dev/block/by-name/${part.name}"
        val t = Shell.quote(into.absolutePath)
        val cmd = "S=$s; [ -b \$S ] || { echo \"\$S is not a block device\"; exit 3; }; [ -f $t ] || { echo 'temp file missing'; exit 5; }; " +
            "dd if=\$S of=$t bs=1048576 2>/dev/null || { echo 'read failed'; exit 4; }; sha256sum \$S"
        val poll = launch(Dispatchers.IO) { while (isActive) { onBytes(into.length()); delay(150) } }
        val r = try { Shell.su(cmd, 10 * 60_000) } finally { poll.cancel() }
        onBytes(into.length())
        val sha = r.lines.lastOrNull()?.trim()?.substringBefore(' ')?.lowercase()
        if (r.ok && sha != null && SHA.matches(sha)) Result.success(sha)
        else Result.failure(IllegalStateException(r.out.trim().lines().lastOrNull()?.ifBlank { null } ?: "exit ${r.code}"))
    }

    suspend fun partitionSize(name: String): Long? =
        Shell.su("blockdev --getsize64 /dev/block/by-name/$name").out.trim().lines().lastOrNull()?.trim()?.toLongOrNull()

    suspend fun partitionSha(name: String): String? {
        val r = Shell.su("sha256sum /dev/block/by-name/$name", 5 * 60_000)
        val sha = r.lines.lastOrNull()?.trim()?.substringBefore(' ')?.lowercase()
        return if (r.ok && sha != null && SHA.matches(sha)) sha else null
    }

    // ---------------------------------------------------------------- hashing and copies

    val SHA = Regex("[0-9a-f]{64}")

    /** Copies [input] to [output] (if given) and returns the sha256 of the bytes. */
    suspend fun copyHash(input: InputStream, output: OutputStream?, onBytes: (Long) -> Unit = {}): Pair<String, Long> =
        withContext(Dispatchers.IO) {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(BUF)
            var total = 0L
            var last = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                output?.write(buf, 0, n)
                total += n
                if (total - last >= 4 * BUF) { onBytes(total); last = total }
            }
            output?.flush()
            onBytes(total)
            hex(md.digest()) to total
        }

    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    fun startsWithMagic(f: File): Boolean = runCatching {
        f.inputStream().use { i -> val b = ByteArray(8); i.read(b) == 8 && String(b, Charsets.US_ASCII) == MAGIC }
    }.getOrDefault(false)

    /** Lines "<sha256>  <file>" as written by sha256sum. */
    fun parseSums(text: String): Map<String, String> = text.lines().mapNotNull { l ->
        val m = Regex("^([0-9a-fA-F]{64})\\s+\\*?(.+?)\\s*$").find(l.trim()) ?: return@mapNotNull null
        m.groupValues[2].substringAfterLast('/') to m.groupValues[1].lowercase()
    }.toMap()

    fun sumsText(parts: List<Pair<String, String>>): String = parts.joinToString("") { (file, sha) -> "$sha  $file\n" }

    fun parseInfoJson(text: String): BackupInfo? = runCatching {
        val o = JSONObject(text)
        BackupInfo(
            source = INFO,
            firmwares = listOfNotNull(o.optString("firmware").ifBlank { null }),
            slots = listOfNotNull(o.optString("slot").ifBlank { null }),
            magisk = o.optString("magisk").ifBlank { null },
            date = o.optString("date").ifBlank { null },
            complete = o.optBoolean("complete", true),
        )
    }.getOrNull()

    /** The root kit appends one block per run; every block's firmware and slot lines are returned. */
    fun parseKitInfo(text: String): BackupInfo {
        val fw = text.lines().filter { it.startsWith("firmware:") }.map { it.substringAfter(':').trim() }
        val slot = text.lines().filter { it.startsWith("active slot:") }.map { it.substringAfter(':').trim() }
        return BackupInfo(KIT_INFO, fw, slot, date = text.lines().firstOrNull { it.startsWith("boot backup") }?.substringAfter(" - ")?.trim())
    }

    fun safeName(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
}
