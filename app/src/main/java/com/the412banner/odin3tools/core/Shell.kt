package com.the412banner.odin3tools.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class ShellResult(val code: Int, val out: String) {
    val ok get() = code == 0
    val lines get() = out.lines().filter { it.isNotBlank() }
}

/** Where root commands go: Magisk's su, or AYN's built-in root service (pservice) when Magisk has not allowed the app. */
enum class RootVia(val label: String) { NONE("none"), MAGISK("Magisk"), AYN("AYN root") }

/**
 * Runs shell commands as the app user (`sh -c`) or as root: through Magisk (`su -c`) when Magisk allows this app,
 * otherwise through AYN's PServer. PServer returns only the first output line and cuts commands at 256 characters,
 * so for it each command goes into a file in files/ps, runs in the background in its own process group, and its
 * output and exit code are read from files the app created (they stay owned by the app).
 */
object Shell {
    @Volatile
    var via: RootVia = RootVia.NONE
        private set
    val rooted get() = via != RootVia.NONE

    private var dir: File? = null
    private val seq = AtomicInteger()

    /** Once per process: the app screen and the Quick Settings tile both call it, and a second run would delete running jobs' files. */
    @Synchronized
    fun init(ctx: Context) {
        if (dir != null) return
        val d = File(ctx.filesDir, "ps")
        // Jobs left by a killed app process (e.g. a live log) keep running as root: stop their process groups.
        val left = d.listFiles { f -> f.name.endsWith(".p") }?.mapNotNull { runCatching { it.readText().trim().toInt() }.getOrNull() }.orEmpty()
        if (left.isNotEmpty()) Thread { left.forEach { PServer.run("kill -9 -- -$it") } }.start()
        d.deleteRecursively()
        d.mkdirs()
        d.setReadable(true, false); d.setWritable(true, false); d.setExecutable(true, false)
        dir = d
    }

    suspend fun checkRoot(timeoutMs: Long = 20_000): Boolean = withContext(Dispatchers.IO) {
        val r = exec(listOf("su", "-c", "id -u"), timeoutMs)
        via = when {
            r.ok && r.out.trim().lines().lastOrNull()?.trim() == "0" -> RootVia.MAGISK
            dir != null && aynWorks() -> RootVia.AYN
            else -> RootVia.NONE
        }
        rooted
    }

    private fun aynWorks(): Boolean = PServer.run("id -u").trim() == "0"

    suspend fun su(cmd: String, timeoutMs: Long = 30_000): ShellResult = withContext(Dispatchers.IO) {
        if (via == RootVia.AYN) ayn(cmd, timeoutMs, null) else exec(listOf("su", "-c", cmd), timeoutMs)
    }

    suspend fun sh(cmd: String, timeoutMs: Long = 15_000): ShellResult =
        withContext(Dispatchers.IO) { exec(listOf("sh", "-c", cmd), timeoutMs) }

    suspend fun run(cmd: String, root: Boolean, timeoutMs: Long = 30_000): ShellResult =
        if (root) su(cmd, timeoutMs) else sh(cmd, timeoutMs)

    private fun exec(argv: List<String>, timeoutMs: Long): ShellResult = try {
        val p = ProcessBuilder(argv).redirectErrorStream(true).start()
        runCatching { p.outputStream.close() }
        val sb = StringBuilder()
        val reader = Thread {
            runCatching {
                p.inputStream.bufferedReader().forEachLine { synchronized(sb) { sb.append(it).append('\n') } }
            }
        }
        reader.start()
        if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            p.destroy()
            reader.join(500)
            ShellResult(124, synchronized(sb) { sb.toString() } + "(timed out)")
        } else {
            reader.join(2_000)
            ShellResult(p.exitValue(), synchronized(sb) { sb.toString() })
        }
    } catch (e: Exception) {
        ShellResult(127, e.message ?: "could not start ${argv.firstOrNull()}")
    }

    /**
     * Runs [cmd] and hands every output line to [onLine] as it arrives. Returns the exit code.
     * Cancelling the calling coroutine stops the process.
     */
    suspend fun stream(cmd: String, root: Boolean, onLine: (String) -> Unit): Int = withContext(Dispatchers.IO) {
        if (root && via == RootVia.AYN) return@withContext ayn(cmd, 0, onLine).code
        val argv = if (root) listOf("su", "-c", cmd) else listOf("sh", "-c", cmd)
        val p = try {
            ProcessBuilder(argv).redirectErrorStream(true).start()
        } catch (e: Exception) {
            onLine("ERROR: ${e.message}")
            return@withContext 127
        }
        runCatching { p.outputStream.close() }
        val job = coroutineContext[Job]
        val handle = job?.invokeOnCompletion { p.destroy() }
        try {
            val reader = p.inputStream.bufferedReader()
            while (true) {
                val line = reader.readLine() ?: break
                onLine(line)
            }
            p.waitFor()
        } catch (e: Exception) {
            p.destroy()
            -1
        } finally {
            handle?.dispose()
        }
    }

    // ------------------------------------------------------------------ AYN PServer

    private class AynJob(val files: List<File>, val cmd: File, val out: File, val rc: File, val pid: File, val start: File)

    private fun newJob(cmd: String): AynJob {
        val d = dir ?: error("root work folder missing")
        val n = "j${seq.incrementAndGet()}"
        fun make(ext: String) = File(d, "$n.$ext").apply {
            writeText("")
            setReadable(true, false); setWritable(true, false)
        }
        val c = make("c"); val o = make("o"); val r = make("r"); val p = make("p"); val w = make("w")
        c.writeText(cmd + "\n")
        w.writeText(
            // The outer sh must not keep pservice's output pipe open, or pservice waits for the whole job to end.
            "setsid sh -c \"sh ${c.path} > ${o.path} 2>&1 < /dev/null; echo \\\$? > ${r.path}\" > /dev/null 2>&1 < /dev/null &\n" +
                "echo \$! > ${p.path}\n",
        )
        return AynJob(listOf(c, o, r, p, w), c, o, r, p, w)
    }

    private suspend fun ayn(cmd: String, timeoutMs: Long, onLine: ((String) -> Unit)?): ShellResult {
        val j = try { newJob(cmd) } catch (e: Exception) { return ShellResult(127, "ERROR: ${e.message}") }
        val started = PServer.run("sh ${j.start.path}")
        if (started.startsWith("ERROR:")) { j.files.forEach { it.delete() }; return ShellResult(127, started) }
        val sb = StringBuilder()
        var pending = ByteArray(0)
        var off = 0L
        var done = false
        fun emit(bytes: ByteArray, flush: Boolean) {
            var all = pending + bytes
            val nl = all.lastIndexOf('\n'.code.toByte())
            if (nl >= 0) {
                String(all, 0, nl, Charsets.UTF_8).split('\n').forEach { sb.append(it).append('\n'); onLine?.invoke(it) }
                all = all.copyOfRange(nl + 1, all.size)
            }
            pending = all
            if (flush && pending.isNotEmpty()) {
                val last = String(pending, Charsets.UTF_8)
                sb.append(last).append('\n'); onLine?.invoke(last)
                pending = ByteArray(0)
            }
        }
        val t0 = System.currentTimeMillis()
        var pause = 8L
        try {
            while (true) {
                val chunk = readFrom(j.out, off)
                if (chunk.isNotEmpty()) { off += chunk.size; emit(chunk, false); pause = 8L }
                val rc = runCatching { j.rc.readText().trim() }.getOrDefault("")
                if (rc.isNotEmpty()) {
                    val rest = readFrom(j.out, off)
                    off += rest.size
                    emit(rest, true)
                    done = true
                    return ShellResult(rc.toIntOrNull() ?: -1, sb.toString())
                }
                if (timeoutMs > 0 && System.currentTimeMillis() - t0 > timeoutMs) {
                    return ShellResult(124, sb.toString() + "(timed out)")
                }
                delay(pause)
                pause = minOf(pause * 2, 120L)
            }
        } finally {
            withContext(NonCancellable) {
                if (!done) kill(j)
                j.files.forEach { it.delete() }
            }
        }
    }

    private fun kill(j: AynJob) {
        val pid = runCatching { j.pid.readText().trim().toInt() }.getOrNull() ?: return
        PServer.run("kill -9 -- -$pid")
    }

    private fun readFrom(f: File, off: Long): ByteArray = runCatching {
        RandomAccessFile(f, "r").use { raf ->
            val len = raf.length()
            if (len <= off) ByteArray(0) else {
                raf.seek(off)
                ByteArray((len - off).toInt()).also { raf.readFully(it) }
            }
        }
    }.getOrDefault(ByteArray(0))

    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
