package com.the412banner.odin3tools.core

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class TestOptions(
    val repeat: Int = 1,
    val process: String = "both", // signed | unsigned | both
    val stopOnFail: Boolean = false,
    val saveReport: Boolean = true,
    val libPath: String = Tools.DEFAULT_LIB_PATH,
)

data class TestRun(val time: Long, val passed: Int, val total: Int, val ms: Long)

class Prefs(ctx: Context) {
    private val p: SharedPreferences = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    /** Version of the disclaimer the user accepted on the first-start screen (0 = never). */
    var disclaimerAccepted: Int
        get() = p.getInt("disclaimer", 0)
        set(v) = p.edit().putInt("disclaimer", v).apply()

    /** The user confirmed turning the NPU on or off in the app once; until then the Quick Settings tile only opens the app. */
    var npuTileAck: Boolean
        get() = p.getBoolean("npu_tile_ack", false)
        set(v) = p.edit().putBoolean("npu_tile_ack", v).apply()

    var theme: String
        get() = p.getString("theme", "system") ?: "system"
        set(v) = p.edit().putString("theme", v).apply()

    /** In-app text size key (see TEXT_SIZES); the system font size is not used. */
    var textSize: String
        get() = p.getString("text_size", "normal") ?: "normal"
        set(v) = p.edit().putString("text_size", v).apply()

    var checkUpdates: Boolean
        get() = p.getBoolean("check_updates", true)
        set(v) = p.edit().putBoolean("check_updates", v).apply()

    var testOptions: TestOptions
        get() = TestOptions(
            repeat = p.getInt("t_repeat", 1),
            process = p.getString("t_process", "both") ?: "both",
            stopOnFail = p.getBoolean("t_stop", false),
            saveReport = p.getBoolean("t_save", true),
            libPath = p.getString("t_lib", Tools.DEFAULT_LIB_PATH) ?: Tools.DEFAULT_LIB_PATH,
        )
        set(o) = p.edit().putInt("t_repeat", o.repeat).putString("t_process", o.process)
            .putBoolean("t_stop", o.stopOnFail).putBoolean("t_save", o.saveReport).putString("t_lib", o.libPath).apply()

    var history: List<TestRun>
        get() = runCatching {
            val a = JSONArray(p.getString("t_history", "[]"))
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                TestRun(o.getLong("t"), o.getInt("p"), o.getInt("n"), o.getLong("ms"))
            }
        }.getOrDefault(emptyList())
        set(v) {
            val a = JSONArray()
            v.take(10).forEach { a.put(JSONObject().put("t", it.time).put("p", it.passed).put("n", it.total).put("ms", it.ms)) }
            p.edit().putString("t_history", a.toString()).apply()
        }
}
