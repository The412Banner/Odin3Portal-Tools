package com.the412banner.odin3tools.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object Net {
    private const val UA = "Odin3PortalTools"

    suspend fun getText(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            try {
                if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null
            } finally {
                c.disconnect()
            }
        }.getOrNull()
    }

    /**
     * Downloads [url] to [out], reporting progress 0..1. When [sha256] is given the file must match it.
     */
    suspend fun download(url: String, out: File, sha256: String?, onProgress: (Float) -> Unit): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                out.parentFile?.mkdirs()
                val c = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", UA)
                }
                val md = MessageDigest.getInstance("SHA-256")
                try {
                    check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
                    val total = c.contentLengthLong
                    var done = 0L
                    c.inputStream.use { input ->
                        out.outputStream().use { o ->
                            val buf = ByteArray(1 shl 16)
                            while (true) {
                                ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                o.write(buf, 0, n)
                                md.update(buf, 0, n)
                                done += n
                                if (total > 0) onProgress(done.toFloat() / total)
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
                val got = md.digest().joinToString("") { "%02x".format(it) }
                if (sha256 != null && !got.equals(sha256, ignoreCase = true)) {
                    out.delete()
                    error("checksum does not match (got ${got.take(12)}…, expected ${sha256.take(12)}…)")
                }
                out
            }
        }
}
