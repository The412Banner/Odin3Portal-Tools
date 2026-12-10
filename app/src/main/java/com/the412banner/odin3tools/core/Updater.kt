package com.the412banner.odin3tools.core

import org.json.JSONArray

/** Looks for newer app releases (tags app-vX.Y.Z) in the Odin3Portal-Tools repo. */
object Updater {
    const val PAGE = "https://github.com/${Tools.REPO}/releases"
    private const val API = "https://api.github.com/repos/${Tools.REPO}/releases?per_page=30"

    data class Release(val tag: String, val version: String, val apkUrl: String?, val apkName: String?, val sha256: String?, val page: String, val notes: String = "")

    sealed class Check {
        data class Newer(val release: Release) : Check()
        data class UpToDate(val latest: String?) : Check()
        data object Failed : Check()
    }

    suspend fun check(current: String): Check {
        val json = Net.getText(API) ?: return Check.Failed
        return runCatching {
            val arr = JSONArray(json)
            var best: Release? = null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optBoolean("draft") || o.optBoolean("prerelease")) continue
                val tag = o.getString("tag_name")
                if (!tag.startsWith("app-v")) continue
                var url: String? = null
                var name: String? = null
                var sha: String? = null
                val assets = o.optJSONArray("assets")
                if (assets != null) for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    if (a.getString("name").endsWith(".apk")) {
                        url = a.getString("browser_download_url"); name = a.getString("name")
                        sha = a.optString("digest", "").removePrefix("sha256:").ifBlank { null }
                        break
                    }
                }
                val r = Release(tag, tag.removePrefix("app-v"), url, name, sha, o.optString("html_url", PAGE), o.optString("body", "").trim())
                if (best == null || compare(r.version, best.version) > 0) best = r
            }
            val b = best
            if (b != null && b.apkUrl != null && compare(b.version, current) > 0) Check.Newer(b) else Check.UpToDate(b?.version)
        }.getOrElse { Check.Failed }
    }

    fun compare(a: String, b: String): Int {
        val pa = a.substringBefore('-').split('.')
        val pb = b.substringBefore('-').split('.')
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrNull(i)?.toIntOrNull() ?: 0
            val y = pb.getOrNull(i)?.toIntOrNull() ?: 0
            if (x != y) return x.compareTo(y)
        }
        return 0
    }
}
