package com.the412banner.odin3tools.core.monitor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import com.the412banner.odin3tools.core.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** One CPU cluster (cpufreq policy). Clocks in MHz. */
data class Cluster(val label: String, val curMhz: Int?, val capMhz: Int?, val maxMhz: Int?)

/** A temperature with the throttle points that apply to it (name to °C). */
data class Temp(val key: String, val label: String, val c: Float?, val limits: List<Pair<String, Float>>, val warnMargin: Float)

data class Sample(
    val time: Long,
    val clusters: List<Cluster>,
    val gpuMhz: Int?,
    val gpuCapMhz: Int?,
    val gpuBusy: Int?,
    val temps: List<Temp>,
    val battPct: Int?,
    val battC: Float?,
    /** Positive = into the battery (charging), negative = drawn from it. */
    val battMa: Int?,
    val battMv: Int?,
    val battW: Float?,
    val battStatus: String,
    /** PowerManager thermal status 0..6, null if unknown. */
    val thermalStatus: Int?,
    /** Package in front; null = not read (no root), "" = none. */
    val app: String?,
) {
    fun temp(key: String) = temps.firstOrNull { it.key == key }
}

data class RecState(
    val active: Boolean = false,
    val path: String? = null,
    val samples: Int = 0,
    val startedAt: Long = 0,
    val note: String? = null,
    val error: String? = null,
)

/** Shared between the screen and the recording service (same process). */
object MonitorHub {
    val latest = MutableStateFlow<Sample?>(null)
    val rec = MutableStateFlow(RecState())
}

/**
 * Reads clocks and temperatures from sysfs. Files the app can read directly are read directly; the rest (and the
 * foreground app) go into ONE root command per sample. On the Odin 3 Portal (SELinux permissive) every sysfs value
 * used here is readable without root; only `dumpsys` needs root.
 */
object MonitorSampler {
    private const val CPUFREQ = "/sys/devices/system/cpu/cpufreq"
    private const val KGSL = "/sys/class/kgsl/kgsl-3d0"
    private const val THERMAL = "/sys/class/thermal"
    private const val BATT = "/sys/class/power_supply/battery"
    private const val FG_KEY = "@FG"

    private class Policy(val label: String, val cur: String, val cap: String, val maxMhz: Int?)

    /**
     * A temperature group: all zones whose type matches [types], highest value wins. Limits are the trip points
     * [trips] (index to name) of the zone in [limitZones]; [fallback] when they cannot be read. Trip indexes and fallback
     * values are the Odin's (live scan 2026-12-08). [limitZones]: the first that exists is used (Odin 3 names, then
     * Odin 2 Portal names: cpu-1-0 / xo-therm carry the same 108/110 and 78/80 °C trips, live scan 2026-12-12).
     */
    private class Group(
        val key: String, val label: String, val types: Regex, val limitZones: List<String>,
        val trips: List<Pair<Int, String>>, val fallback: List<Float>, val warnMargin: Float,
    )

    private val GROUPS = listOf(
        Group("cpu", "CPU", Regex("""cpu-\d+-\d+(-\d+)?"""), listOf("cpu-0-0-0", "cpu-1-0"), listOf(2 to "pause", 3 to "off"), listOf(108f, 110f), 10f),
        Group("gpu", "GPU", Regex("""gpuss-\d+"""), listOf("gpuss-1"), listOf(2 to "cap"), listOf(95f), 10f),
        // The thermal HAL "skin" sensor follows sys-therm-2 (compared live 12-09); its trips are the HAL light/critical levels.
        Group("skin", "Skin", Regex("sys-therm-2"), listOf("sys-therm-2"), listOf(1 to "light", 2 to "critical"), listOf(48f, 60f), 5f),
        Group("board", "Board", Regex("sys-therm-0|xo-therm"), listOf("sys-therm-0", "xo-therm"), listOf(2 to "pause", 3 to "off"), listOf(78f, 80f), 5f),
        Group("ddr", "Memory", Regex("ddr"), listOf("ddr"), listOf(1 to "cap"), listOf(90f), 10f),
    )

    private class GroupProbe(val g: Group, val paths: List<String>, val limits: List<Pair<String, Float>>)

    private class Probe(
        val rooted: Boolean,
        val policies: List<Policy>,
        val groups: List<GroupProbe>,
    ) {
        val paths: List<String> = buildList {
            policies.forEach { add(it.cur); add(it.cap) }
            add("$KGSL/gpuclk"); add("$KGSL/devfreq/cur_freq"); add("$KGSL/max_clock_mhz")
            add("$KGSL/gpu_busy_percentage"); add("$KGSL/gpubusy")
            add("$BATT/current_now")
            groups.forEach { addAll(it.paths) }
        }.distinct()
    }

    private val lock = Mutex()
    @Volatile private var probe: Probe? = null
    @Volatile private var flipSign: Boolean? = null

    private fun direct(path: String): String? =
        runCatching { File(path).readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }

    /**
     * Reads [paths]: directly where possible, the rest plus [rootExtra] (lines "key=value") in one root command.
     * Returns path (or extra key) to value.
     */
    private suspend fun readMany(paths: Collection<String>, rootExtra: Map<String, String> = emptyMap()): Map<String, String?> =
        withContext(Dispatchers.IO) {
            val out = HashMap<String, String?>()
            val failed = ArrayList<String>()
            for (p in paths) {
                val d = direct(p)
                out[p] = d
                if (d == null) failed.add(p)
            }
            if (Shell.rooted && (failed.isNotEmpty() || rootExtra.isNotEmpty())) {
                val cmd = buildString {
                    failed.forEach { p -> append("printf '%s=%s\\n' ${Shell.quote(p)} \"\$(cat ${Shell.quote(p)} 2>/dev/null)\"; ") }
                    rootExtra.forEach { (k, c) -> append("printf '%s=%s\\n' ${Shell.quote(k)} \"\$($c)\"; ") }
                }
                val r = Shell.su(cmd, 5_000)
                r.out.lineSequence().forEach { line ->
                    val i = line.indexOf('=')
                    if (i > 0) {
                        val k = line.substring(0, i)
                        if (k in out || k in rootExtra) out[k] = line.substring(i + 1).trim().ifEmpty { null }
                    }
                }
            }
            out
        }

    private suspend fun probe(): Probe = lock.withLock {
        probe?.takeIf { it.rooted || !Shell.rooted }?.let { return it }
        val p = withContext(Dispatchers.IO) { doProbe() }
        probe = p
        p
    }

    private suspend fun doProbe(): Probe {
        val rooted = Shell.rooted
        // CPU clusters
        var dirs = File(CPUFREQ).listFiles { f -> f.name.startsWith("policy") }?.map { it.path }.orEmpty()
        if (dirs.isEmpty() && rooted) dirs = Shell.su("ls -d $CPUFREQ/policy* 2>/dev/null").lines
        if (dirs.isEmpty()) dirs = listOf("$CPUFREQ/policy0", "$CPUFREQ/policy6")
        dirs = dirs.sortedBy { it.substringAfterLast("policy").toIntOrNull() ?: 0 }
        val info = readMany(dirs.flatMap { listOf("$it/related_cpus", "$it/cpuinfo_max_freq") })
        val policies = dirs.map { d ->
            val cpus = info["$d/related_cpus"]?.split(' ')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
            val n = d.substringAfterLast("policy")
            val label = when {
                cpus.size > 1 -> "cpu${cpus.first()}-${cpus.last()}"
                cpus.size == 1 -> "cpu${cpus.first()}"
                else -> "cpu$n"
            }
            Policy(label, "$d/scaling_cur_freq", "$d/scaling_max_freq", mhzFromKhz(info["$d/cpuinfo_max_freq"]))
        }

        // Thermal zones: type of each zone
        val zoneDirs = File(THERMAL).listFiles { f -> f.name.startsWith("thermal_zone") }?.map { it.path }.orEmpty()
        val types = HashMap<String, String>() // zone dir -> type
        if (zoneDirs.isNotEmpty()) {
            val t = readMany(zoneDirs.map { "$it/type" })
            zoneDirs.forEach { z -> t["$z/type"]?.let { types[z] = it } }
        } else if (rooted) {
            Shell.su("for z in $THERMAL/thermal_zone*; do printf '%s|%s\\n' \"\$z\" \"\$(cat \$z/type 2>/dev/null)\"; done", 10_000).lines.forEach {
                val i = it.indexOf('|')
                if (i > 0 && i < it.length - 1) types[it.substring(0, i)] = it.substring(i + 1).trim()
            }
        }
        val tripPaths = GROUPS.flatMap { g ->
            val z = g.limitZones.firstNotNullOfOrNull { n -> types.entries.firstOrNull { it.value == n }?.key } ?: return@flatMap emptyList()
            g.trips.map { "$z/trip_point_${it.first}_temp" }
        }
        val trips = readMany(tripPaths)
        val groups = GROUPS.mapNotNull { g ->
            val zones = types.entries.filter { g.types.matches(it.value) }.sortedBy { it.key.substringAfterLast("zone").toIntOrNull() ?: 0 }
            if (zones.isEmpty()) return@mapNotNull null
            val lz = g.limitZones.firstNotNullOfOrNull { n -> types.entries.firstOrNull { it.value == n }?.key }
            val limits = g.trips.mapIndexed { i, (idx, name) ->
                val live = lz?.let { trips["$it/trip_point_${idx}_temp"]?.toIntOrNull() }?.let { it / 1000f }?.takeIf { it > 0f && it < 200f }
                name to (live ?: g.fallback[i])
            }
            GroupProbe(g, zones.map { "${it.key}/temp" }, limits)
        }
        return Probe(rooted, policies, groups)
    }

    private fun mhzFromKhz(v: String?) = v?.toLongOrNull()?.takeIf { it > 0 }?.let { (it / 1000).toInt() }
    private fun mhzFromHz(v: String?) = v?.toLongOrNull()?.takeIf { it > 0 }?.let { (it / 1_000_000).toInt() }
    private fun celsius(v: String?): Float? = v?.toLongOrNull()?.let { it / 1000f }?.takeIf { it > -40f && it < 200f }

    /** Reads one sample. [foreground] adds the package in front (needs root). */
    suspend fun sample(ctx: Context, foreground: Boolean): Sample {
        val p = probe()
        val extra = if (foreground && Shell.rooted) mapOf(FG_KEY to "dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity") else emptyMap()
        val v = readMany(p.paths, extra)

        val clusters = p.policies.map { Cluster(it.label, mhzFromKhz(v[it.cur]), mhzFromKhz(v[it.cap]), it.maxMhz) }
        val gpuMhz = mhzFromHz(v["$KGSL/gpuclk"]) ?: mhzFromHz(v["$KGSL/devfreq/cur_freq"])
        val gpuCap = v["$KGSL/max_clock_mhz"]?.toIntOrNull()?.takeIf { it > 0 }
        val gpuBusy = v["$KGSL/gpu_busy_percentage"]?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() }
            ?: v["$KGSL/gpubusy"]?.trim()?.split(Regex("""\s+"""))?.let { parts ->
                val b = parts.getOrNull(0)?.toLongOrNull(); val t = parts.getOrNull(1)?.toLongOrNull()
                if (b != null && t != null && t > 0) (b * 100 / t).toInt() else null
            }
        val temps = p.groups.map { gp ->
            val max = gp.paths.mapNotNull { celsius(v[it]) }.maxOrNull()
            Temp(gp.g.key, gp.g.label, max, gp.limits, gp.g.warnMargin)
        }
        val app = if (extra.isEmpty()) null else v[FG_KEY]?.let { parseTop(it) } ?: ""
        val b = battery(ctx, v["$BATT/current_now"])
        val ts = runCatching { ctx.getSystemService(PowerManager::class.java)?.currentThermalStatus }.getOrNull()
        return Sample(
            time = System.currentTimeMillis(), clusters = clusters, gpuMhz = gpuMhz, gpuCapMhz = gpuCap, gpuBusy = gpuBusy,
            temps = temps, battPct = b.pct, battC = b.c, battMa = b.ma, battMv = b.mv, battW = b.w, battStatus = b.status,
            thermalStatus = ts, app = app,
        )
    }

    private val TOP = Regex("""ActivityRecord\{\S+ u\d+ ([^/\s]+)/""")
    fun parseTop(line: String): String = TOP.find(line)?.groupValues?.get(1).orEmpty()

    private class Batt(val pct: Int?, val c: Float?, val ma: Int?, val mv: Int?, val w: Float?, val status: String)

    private fun battery(ctx: Context, sysfsCurrent: String?): Batt {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val s: Intent? = runCatching { ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val status = s?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        var pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (pct !in 0..100) {
            val level = s?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = s?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        }
        // CURRENT_NOW is µA by the Android docs (the Odin's charge counter is µAh, current_now µA, negative when discharging).
        // Some devices report mA: detected from the charge counter, like BatteryLog does.
        val counter = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: Int.MIN_VALUE
        val milli = counter > 0 && pct in 1..100 && counter.toLong() * 100 / pct < 100_000
        val raw = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        var ma: Int? = when {
            raw != Int.MIN_VALUE && raw != 0 -> if (milli) raw else raw / 1000
            else -> sysfsCurrent?.toLongOrNull()?.takeIf { it != 0L }?.let { (it / 1000).toInt() }
        }
        if (status == BatteryManager.BATTERY_STATUS_DISCHARGING && ma != null && flipSign == null) flipSign = ma > 0
        if (flipSign == true && ma != null) ma = -ma
        val mv = s?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }
        val deci = s?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val w = if (ma != null && mv != null) mv / 1000f * ma / 1000f else null
        val st = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            else -> "Unknown"
        }
        return Batt(pct.takeIf { it in 0..100 }, if (deci == Int.MIN_VALUE) null else deci / 10f, ma, mv, w, st)
    }

    val THERMAL_STATUS = listOf("None", "Light", "Moderate", "Severe", "Critical", "Emergency", "Shutdown")
}
