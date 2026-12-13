package com.the412banner.odin3tools.core

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Files in the shared Download folder. The root kit and the NPU Settings scripts are picked from
 * there in AYN's "Run script as Root", and they write their results there.
 * Uses direct file access when "All files access" is granted, otherwise root.
 */
object Storage {
    const val DL = "/storage/emulated/0/Download"

    fun hasFileAccess(): Boolean = Environment.isExternalStorageManager()

    fun fileAccessIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))

    fun canUse() = hasFileAccess() || Shell.rooted

    fun path(rel: String) = "$DL/$rel"

    data class Stat(val exists: Boolean, val size: Long, val mtime: Long)

    suspend fun stat(rel: String): Stat = withContext(Dispatchers.IO) {
        if (hasFileAccess()) {
            val f = File(path(rel))
            Stat(f.exists(), if (f.exists()) f.length() else 0, if (f.exists()) f.lastModified() else 0)
        } else if (Shell.rooted) {
            val r = Shell.su("stat -c '%s %Y' ${Shell.quote(path(rel))} 2>/dev/null")
            val p = r.out.trim().split(" ")
            if (r.ok && p.size == 2) Stat(true, p[0].toLongOrNull() ?: 0, (p[1].toLongOrNull() ?: 0) * 1000) else Stat(false, 0, 0)
        } else Stat(false, 0, 0)
    }

    suspend fun readText(rel: String): String? = withContext(Dispatchers.IO) {
        if (hasFileAccess()) {
            val f = File(path(rel))
            if (f.isFile) runCatching { f.readText() }.getOrNull() else null
        } else if (Shell.rooted) {
            val r = Shell.su("cat ${Shell.quote(path(rel))}")
            if (r.ok) r.out else null
        } else null
    }

    suspend fun exists(rel: String): Boolean = stat(rel).exists

    /** Newest file in Download matching prefix*suffix (e.g. magisk_patched-*.img). */
    suspend fun newest(prefix: String, suffix: String): String? = withContext(Dispatchers.IO) {
        if (hasFileAccess()) {
            File(DL).listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.name.endsWith(suffix) }
                ?.maxByOrNull { it.lastModified() }?.name
        } else if (Shell.rooted) {
            Shell.su("ls -t $DL/$prefix*$suffix 2>/dev/null | head -1").out.trim().substringAfterLast('/').ifBlank { null }
        } else null
    }

    /** All files in Download matching prefix*suffix, newest first. */
    suspend fun matching(prefix: String, suffix: String): List<String> = withContext(Dispatchers.IO) {
        if (hasFileAccess()) {
            File(DL).listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.name.endsWith(suffix) }
                ?.sortedByDescending { it.lastModified() }?.map { it.name }.orEmpty()
        } else if (Shell.rooted) {
            Shell.su("ls -t $DL/$prefix*$suffix 2>/dev/null").out.lines().map { it.trim().substringAfterLast('/') }.filter { it.isNotBlank() }
        } else emptyList()
    }

    /** Moves [rels] (relative to Download; missing ones are skipped) into the folder [dest]. Nothing is deleted. Returns what was moved. */
    suspend fun moveInto(ctx: Context, rels: List<String>, dest: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val moved = mutableListOf<String>()
            if (hasFileAccess()) {
                val d = File(path(dest))
                d.mkdirs()
                check(d.isDirectory) { "cannot make Download/$dest" }
                rels.forEach { r ->
                    val f = File(path(r))
                    if (f.exists()) {
                        check(f.renameTo(File(d, f.name))) { "cannot move Download/$r" }
                        moved += r
                    }
                }
            } else if (Shell.rooted) {
                val q = Shell.quote(path(dest))
                val cmd = "mkdir -p $q || echo FAIL; " + rels.joinToString("; ") { r ->
                    val p = Shell.quote(path(r))
                    "if [ -e $p ]; then mv $p $q/ && echo ${Shell.quote(r)} || echo FAIL; fi"
                }
                val res = Shell.su(cmd)
                val lines = res.out.lines().map { it.trim() }.filter { it.isNotBlank() }
                check("FAIL" !in lines) { "move failed: " + lines.joinToString(", ") }
                moved += lines
            } else error("Allow file access first")
            scan(ctx, moved.map { path(dest) + "/" + it.substringAfterLast('/') })
            moved
        }
    }

    /** Copies [files] (source -> path relative to Download) and makes them visible to file pickers. */
    suspend fun copyIn(ctx: Context, files: List<Pair<File, String>>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (hasFileAccess()) {
                files.forEach { (src, rel) ->
                    val dst = File(path(rel))
                    dst.parentFile?.mkdirs()
                    src.inputStream().use { i -> dst.outputStream().use { i.copyTo(it) } }
                }
            } else if (Shell.rooted) {
                val cmd = files.joinToString(" && ") { (src, rel) ->
                    val dst = path(rel)
                    "mkdir -p ${Shell.quote(File(dst).parent ?: DL)} && cp -f ${Shell.quote(src.absolutePath)} ${Shell.quote(dst)}"
                }
                val r = Shell.su(cmd)
                check(r.ok) { r.out.ifBlank { "copy failed" } }
            } else error("Allow file access first")
            scan(ctx, files.map { path(it.second) })
        }
    }

    suspend fun writeText(ctx: Context, rel: String, text: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = File(ctx.cacheDir, "w-" + rel.substringAfterLast('/'))
            tmp.writeText(text)
            copyIn(ctx, listOf(tmp to rel)).getOrThrow()
            tmp.delete()
            path(rel)
        }
    }

    fun scan(ctx: Context, paths: List<String>) {
        MediaScannerConnection.scanFile(ctx, paths.toTypedArray(), null, null)
    }
}
