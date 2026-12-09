package com.the412banner.odin3tools.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class ShellResult(val code: Int, val out: String) {
    val ok get() = code == 0
    val lines get() = out.lines().filter { it.isNotBlank() }
}

/**
 * Runs shell commands as the app user (`sh -c`) or as root through Magisk (`su -c`).
 * The first `su` call makes Magisk ask the user to grant root to this app.
 */
object Shell {
    /** Magisk 31.1 on the Odin 3 Portal has su only in /debug_ramdisk, not on PATH. */
    private val SU_PATHS = listOf("/system/bin/su", "/system/xbin/su", "/debug_ramdisk/su", "/sbin/su")
    val suBin: String by lazy { SU_PATHS.firstOrNull { runCatching { File(it).exists() }.getOrDefault(false) } ?: "su" }

    @Volatile
    var rooted: Boolean = false
        private set

    suspend fun checkRoot(timeoutMs: Long = 20_000): Boolean = withContext(Dispatchers.IO) {
        val r = exec(listOf(suBin, "-c", "id -u"), timeoutMs)
        rooted = r.ok && r.out.trim().lines().lastOrNull()?.trim() == "0"
        rooted
    }

    suspend fun su(cmd: String, timeoutMs: Long = 30_000): ShellResult =
        withContext(Dispatchers.IO) { exec(listOf(suBin, "-c", cmd), timeoutMs) }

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
        val argv = if (root) listOf(suBin, "-c", cmd) else listOf("sh", "-c", cmd)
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

    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
