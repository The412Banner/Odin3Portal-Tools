package com.the412banner.odin3tools.core

import android.content.Context
import android.content.Intent
import org.json.JSONObject
import java.io.File

/** The official Magisk app from github.com/topjohnwu/Magisk releases (not bundled). */
object Magisk {
    const val PKG = "com.topjohnwu.magisk"
    const val TESTED = "31.1"
    const val RELEASES_PAGE = "https://github.com/topjohnwu/Magisk/releases"
    private const val API_LATEST = "https://api.github.com/repos/topjohnwu/Magisk/releases/latest"

    data class Release(val tag: String, val version: String, val name: String, val url: String, val size: Long, val sha256: String?)

    suspend fun latest(): Release? {
        val json = Net.getText(API_LATEST) ?: return null
        return runCatching {
            val o = JSONObject(json)
            val tag = o.getString("tag_name")
            val assets = o.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.getString("name")
                if (name.startsWith("Magisk-") && name.endsWith(".apk")) {
                    val digest = a.optString("digest", "")
                    return@runCatching Release(
                        tag = tag,
                        version = tag.trimStart('v'),
                        name = name,
                        url = a.getString("browser_download_url"),
                        size = a.optLong("size"),
                        sha256 = digest.removePrefix("sha256:").ifBlank { null },
                    )
                }
            }
            null
        }.getOrNull()
    }

    fun apkFile(ctx: Context, rel: Release) = File(ctx.cacheDir, "magisk/${rel.name}")

    fun installedVersion(ctx: Context): String? =
        runCatching { ctx.packageManager.getPackageInfo(PKG, 0).versionName }.getOrNull()

    fun openIntent(ctx: Context): Intent? =
        ctx.packageManager.getLaunchIntentForPackage(PKG)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Magisk app 31.1 (31100) removed the root pop-up: apps are allowed ahead of time in its Superuser tab. */
    const val NO_PROMPT_CODE = 31100L

    fun versionCode(ctx: Context): Long? =
        runCatching { ctx.packageManager.getPackageInfo(PKG, 0).longVersionCode }.getOrNull()

    /** Opens Magisk on its Superuser tab (same extra as Magisk's own launcher shortcut). */
    fun superuserIntent(ctx: Context): Intent? = openIntent(ctx)?.putExtra("section", "superuser")

    /** True while Magisk runs: its su/magisk files are visible to apps (on the Odin in /product/bin). */
    fun active(): Boolean {
        val dirs = System.getenv("PATH")?.split(':').orEmpty() + listOf("/debug_ramdisk", "/sbin")
        return dirs.any { d -> runCatching { File(d, "magisk").exists() || File(d, "su").exists() }.getOrDefault(false) }
    }
}
