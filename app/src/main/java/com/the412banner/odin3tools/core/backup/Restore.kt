package com.the412banner.odin3tools.core.backup

import android.content.ContentResolver
import android.net.Uri
import com.the412banner.odin3tools.core.Shell
import com.the412banner.odin3tools.core.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A folder holding a boot backup: one picked with the file picker, or the root kit's folder in Download. */
sealed class BackupSource {
    abstract val label: String
    abstract val where: String

    data class Tree(val tree: Uri, val dir: Uri, override val label: String, override val where: String) : BackupSource()

    data class Kit(val path: String) : BackupSource() {
        override val label get() = "Root kit backup"
        override val where get() = BootBackup.KIT_DIR
    }
}

enum class CheckState { PASS, FAIL, INFO }

data class Check(val label: String, val state: CheckState, val detail: String = "")

data class RestorePlan(
    val source: BackupSource,
    val target: String,
    val slot: String,
    val firmware: String,
    val image: File?,
    val sha: String?,
    val size: Long,
    val currentSha: String?,
    val checks: List<Check>,
) {
    val same get() = sha != null && sha == currentSha
    val passed get() = image != null && checks.none { it.state == CheckState.FAIL }
    val ready get() = passed && !same
}

object Restore {
    private val kitRoots = listOf("/storage/emulated/0", "/data/media/0")

    /** The root kit's backup folder, if it has a SHA256SUMS (file access, else root). */
    suspend fun findKit(): String? = withContext(Dispatchers.IO) {
        if (Storage.hasFileAccess()) {
            val d = File(kitRoots[0], BootBackup.KIT_DIR)
            if (File(d, BootBackup.SUMS).isFile) return@withContext d.path
        }
        if (!Shell.rooted) return@withContext null
        val cmd = kitRoots.joinToString("; ") { "[ -f $it/${BootBackup.KIT_DIR}/${BootBackup.SUMS} ] && { echo $it/${BootBackup.KIT_DIR}; exit 0; }" } + "; exit 1"
        Shell.su(cmd).let { r -> if (r.ok) r.lines.lastOrNull()?.trim() else null }
    }

    /** The picked folder itself when it holds a backup, else its O3P-backup-* subfolders (newest first). */
    suspend fun findInTree(cr: ContentResolver, tree: Uri): List<BackupSource.Tree> = withContext(Dispatchers.IO) {
        val root = Saf.rootDoc(tree)
        val where = Saf.displayPath(tree)
        val kids = runCatching { Saf.children(cr, tree, root) }.getOrDefault(emptyList())
        if (kids.any { it.name == BootBackup.SUMS }) {
            return@withContext listOf(BackupSource.Tree(tree, root, where.substringAfterLast('/'), where))
        }
        kids.filter { it.isDir && it.name.startsWith(BootBackup.PREFIX) }
            .sortedByDescending { it.modified }
            .map { BackupSource.Tree(tree, it.uri, it.name, "$where/${it.name}") }
    }

    private suspend fun readText(cr: ContentResolver, src: BackupSource, name: String): String? = withContext(Dispatchers.IO) {
        when (src) {
            is BackupSource.Tree -> Saf.find(cr, src.tree, src.dir, name)?.let { Saf.readText(cr, it.uri) }
            is BackupSource.Kit -> {
                val f = File(src.path, name)
                if (Storage.hasFileAccess() && f.isFile) runCatching { f.readText() }.getOrNull()
                else if (Shell.rooted) Shell.su("cat ${Shell.quote(f.path)}").let { if (it.ok) it.out else null }
                else null
            }
        }
    }

    /** Copies [name] from the backup into [dst] (an app file) and returns sha256 and size, or null when missing. */
    private suspend fun copyOut(cr: ContentResolver, src: BackupSource, name: String, dst: File): Pair<String, Long>? = withContext(Dispatchers.IO) {
        when (src) {
            is BackupSource.Tree -> {
                val doc = Saf.find(cr, src.tree, src.dir, name) ?: return@withContext null
                cr.openInputStream(doc.uri)?.use { i -> dst.outputStream().use { o -> BootBackup.copyHash(i, o) } }
            }
            is BackupSource.Kit -> {
                val f = File(src.path, name)
                if (Storage.hasFileAccess() && f.isFile) {
                    f.inputStream().use { i -> dst.outputStream().use { o -> BootBackup.copyHash(i, o) } }
                } else if (Shell.rooted) {
                    val r = Shell.su("[ -f ${Shell.quote(f.path)} ] && [ -f ${Shell.quote(dst.absolutePath)} ] || exit 3; dd if=${Shell.quote(f.path)} of=${Shell.quote(dst.absolutePath)} bs=1048576 2>/dev/null", 120_000)
                    if (!r.ok) null else dst.inputStream().use { BootBackup.copyHash(it, null) }
                } else null
            }
        }
    }

    /**
     * Copies init_boot of the active slot out of the backup into [work] and runs every check. Nothing is written
     * to the device here.
     */
    suspend fun prepare(cr: ContentResolver, src: BackupSource, work: File): RestorePlan {
        val props = BootBackup.props()
        val slot = props.slot
        val target = "init_boot$slot"
        val file = "$target.img"
        val checks = mutableListOf<Check>()
        fun add(label: String, ok: Boolean, detail: String) { checks += Check(label, if (ok) CheckState.PASS else CheckState.FAIL, detail) }
        fun short(s: String?) = s?.take(12)?.plus("…") ?: "none"

        if (!props.slotOk) {
            add("Active slot", false, "unknown slot '${slot}'")
            return RestorePlan(src, target, slot, props.firmware, null, null, 0, null, checks)
        }
        if (!Shell.rooted) add("Root", false, "root is needed to read and write the partition")

        val sumsText = readText(cr, src, BootBackup.SUMS)
        val sums = sumsText?.let { BootBackup.parseSums(it) }.orEmpty()
        val want = sums[file]
        add("Checksum list", sumsText != null && want != null,
            when { sumsText == null -> "${BootBackup.SUMS} not found"; want == null -> "${BootBackup.SUMS} has no line for $file"; else -> "${BootBackup.SUMS} lists $file" })

        val img = BootBackup.newTemp(work, "restore-$file")
        val got = runCatching { copyOut(cr, src, file, img) }.getOrNull()
        val other = if (slot == "_b") "init_boot_a.img" else "init_boot_b.img"
        if (got == null) {
            img.delete()
            val hasOther = sums.containsKey(other)
            add("Image matches checksum", false, "$file not found in the backup" + if (hasOther) " (it has $other, the other slot)" else "")
        } else {
            add("Image matches checksum", want != null && got.first == want, "file ${short(got.first)} · listed ${short(want)}")
        }

        val json = readText(cr, src, BootBackup.INFO)
        val info = json?.let { BootBackup.parseInfoJson(it) } ?: readText(cr, src, BootBackup.KIT_INFO)?.let { BootBackup.parseKitInfo(it) }
        val fws = info?.firmwares?.distinct().orEmpty()
        add("Same firmware", fws.size == 1 && fws[0] == props.firmware,
            when {
                info == null -> "no ${BootBackup.INFO} or ${BootBackup.KIT_INFO} in the backup"
                fws.isEmpty() -> "the backup does not name its firmware"
                fws.size > 1 -> "the backup names ${fws.size} firmwares: ${fws.joinToString()}"
                else -> "backup ${fws[0]} · running ${props.firmware}"
            })

        val partSize = if (Shell.rooted) BootBackup.partitionSize(target) else null
        val imgSize = got?.second ?: -1
        add("Same size as partition", got != null && partSize != null && imgSize == partSize,
            "image ${if (got != null) imgSize else "-"} · partition ${partSize ?: "unknown"} bytes")

        add("Boot image header", got != null && BootBackup.startsWithMagic(img),
            if (got == null) "no image" else if (BootBackup.startsWithMagic(img)) "starts with ${BootBackup.MAGIC}" else "does not start with ${BootBackup.MAGIC}")

        val slots = info?.slots?.distinct().orEmpty()
        add("Active slot", got != null && slots.size == 1 && slots[0] == slot,
            "file $file · backup made on ${slots.joinToString().ifBlank { "unknown slot" }} · active $slot")

        val current = if (Shell.rooted && got != null) BootBackup.partitionSha(target) else null
        if (got != null && current != null) checks += Check(
            "Partition now", CheckState.INFO,
            if (current == got.first) "already the same as the backup, nothing to write" else "${short(current)}, differs from the backup (will be replaced)",
        )
        info?.magisk?.let { checks += Check("Taken with Magisk $it", CheckState.INFO, "init_boot in this backup may be the patched one") }
        if (info?.complete == false) checks += Check("Backup incomplete", CheckState.INFO, "some partitions failed when it was saved")

        return RestorePlan(src, target, slot, props.firmware, if (got != null) img else null, got?.first, partSize ?: -1, current, checks)
    }

    /**
     * Root script that writes the image. It repeats the checks, saves the current partition into [before] (an app
     * file), writes, reads back, and writes the saved copy back if the read-back does not match.
     * Exit: 0 OK, 2 stopped before writing, 10 write failed and the old image is back, 11 put-back failed too.
     */
    fun script(p: RestorePlan, before: File): String {
        val img = p.image ?: error("no image")
        val q = Shell::quote
        return listOf(
            "trap '' PIPE HUP",
            "DEV=/dev/block/by-name/${p.target}",
            "IMG=${q(img.absolutePath)}",
            "OLD=${q(before.absolutePath)}",
            "WANT=${p.sha}",
            "SIZE=${p.size}",
            "stop() { echo \"STOPPED: \$*\"; echo 'Nothing was written.'; exit 2; }",
            "echo \"== restore ${p.target} - \$(date)\"",
            "[ \"\$(getprop ro.boot.slot_suffix)\" = ${q(p.slot)} ] || stop 'the active slot is not ${p.slot}'",
            "[ \"\$(getprop ro.build.display.id)\" = ${q(p.firmware)} ] || stop 'the firmware changed'",
            "[ -b \"\$DEV\" ] || stop \"\$DEV is not a block device\"",
            "[ \"\$(blockdev --getsize64 \"\$DEV\")\" = \"\$SIZE\" ] || stop \"partition size is not \$SIZE\"",
            "[ \"\$(stat -c %s \"\$IMG\")\" = \"\$SIZE\" ] || stop \"image size is not \$SIZE\"",
            "[ \"\$(head -c 8 \"\$IMG\")\" = ${q(BootBackup.MAGIC)} ] || stop 'the image has no boot header'",
            "[ \"\$(sha256sum \"\$IMG\" | cut -d' ' -f1)\" = \"\$WANT\" ] || stop 'the image checksum changed'",
            "[ -f \"\$OLD\" ] || stop 'temp file missing'",
            "echo 'saving the current ${p.target}...'",
            "dd if=\"\$DEV\" of=\"\$OLD\" bs=1048576 2>/dev/null || stop 'could not save the current partition'",
            "OLDSHA=\$(sha256sum \"\$DEV\" | cut -d' ' -f1)",
            "[ \"\$(sha256sum \"\$OLD\" | cut -d' ' -f1)\" = \"\$OLDSHA\" ] || stop 'the saved copy does not match the partition'",
            "echo \"current: \$OLDSHA\"",
            "[ \"\$OLDSHA\" = \"\$WANT\" ] && stop 'the partition already has this image'",
            "[ \"\$(blockdev --getro \"\$DEV\")\" = 1 ] && blockdev --setrw \"\$DEV\"",
            "echo 'writing...'",
            "dd if=\"\$IMG\" of=\"\$DEV\" bs=1048576 conv=notrunc,fsync 2>/dev/null",
            "sync; blockdev --flushbufs \"\$DEV\" 2>/dev/null",
            "NOW=\$(sha256sum \"\$DEV\" | cut -d' ' -f1)",
            "echo \"read back: \$NOW\"",
            "if [ \"\$NOW\" = \"\$WANT\" ]; then echo 'RESULT: OK - ${p.target} matches the backup (read back and checked). Restart to use it.'; exit 0; fi",
            "echo 'PROBLEM: the read-back does not match. Writing the saved copy back...'",
            "dd if=\"\$OLD\" of=\"\$DEV\" bs=1048576 conv=notrunc,fsync 2>/dev/null",
            "sync; blockdev --flushbufs \"\$DEV\" 2>/dev/null",
            "BACK=\$(sha256sum \"\$DEV\" | cut -d' ' -f1)",
            "echo \"read back: \$BACK\"",
            "if [ \"\$BACK\" = \"\$OLDSHA\" ]; then echo 'RESULT: PROBLEM - the write did not check out; the previous image was put back and checked.'; exit 10; fi",
            "echo 'RESULT: PROBLEM - the put-back did not check out either. Do NOT restart. Recover with fastboot and your backup.'",
            "exit 11",
        ).joinToString("\n")
    }
}
