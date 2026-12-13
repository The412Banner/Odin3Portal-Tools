package com.the412banner.odin3tools.core.spec

import com.the412banner.odin3tools.core.Tools
import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import android.system.Os
import android.system.OsConstants
import android.util.DisplayMetrics
import android.view.Display
import com.the412banner.odin3tools.core.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Output of the scan script: `key=value` lines, a key can repeat. */
class Raw(lines: List<String>) {
    /** All pairs in output order (the cpuinfo lines need it). */
    val entries: List<Pair<String, String>> = lines.mapNotNull { l ->
        val i = l.indexOf('=')
        if (i <= 0) null else l.substring(0, i).trim() to l.substring(i + 1).trim()
    }
    private val map: Map<String, List<String>> = entries.groupBy({ it.first }, { it.second })

    fun one(k: String): String? = map[k]?.firstOrNull { it.isNotBlank() }
    fun all(k: String): List<String> = map[k].orEmpty().filter { it.isNotBlank() }
    fun prop(k: String): String? = one("prop.$k")
}

/** What the Android APIs tell without root. */
data class ApiFacts(
    val manufacturer: String = Build.MANUFACTURER,
    val model: String = Build.MODEL,
    val brand: String = Build.BRAND,
    val device: String = Build.DEVICE,
    val product: String = Build.PRODUCT,
    val display: String = Build.DISPLAY,
    val release: String = Build.VERSION.RELEASE,
    val sdk: Int = Build.VERSION.SDK_INT,
    val buildId: String = Build.ID,
    val patch: String = Build.VERSION.SECURITY_PATCH,
    val socModel: String? = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null,
    val socMaker: String? = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER else null,
    val abis32: Int = Build.SUPPORTED_32_BIT_ABIS.size,
    val kernel: String = System.getProperty("os.version") ?: "",
    val cores: Int = Runtime.getRuntime().availableProcessors(),
    val pageSize: Long? = null,
    val glVendor: String? = null,
    val glRenderer: String? = null,
    val glVersion: String? = null,
    val glEs: String? = null,
    val vulkan: String? = null,
    val totalMem: Long? = null,
    val storageTotal: Long? = null,
    val dataTotal: Long? = null,
    val dataFree: Long? = null,
    val cardMounted: Boolean? = null,
    val width: Int? = null,
    val height: Int? = null,
    val rates: List<Float> = emptyList(),
    val hdrTypes: List<Int> = emptyList(),
    val maxNits: Float? = null,
    val wideColor: Boolean? = null,
    val density: Int? = null,
    val densityDefault: Int? = null,
    val inches: Double? = null,
    val batLevel: Int? = null,
    val batStatus: Int? = null,
    val batPlugged: Int? = null,
    val batTemp: Float? = null,
    val batCounter: Long? = null,
    val batProfile: Double? = null,
    val wifiStd: Map<Int, Boolean?> = emptyMap(),
    val wifi5: Boolean? = null,
    val wifi6g: Boolean? = null,
    val features: Set<String> = emptySet(),
    val btOn: Boolean? = null,
    val btLeAudio: Boolean? = null,
    val btLe2m: Boolean? = null,
    val btLeCoded: Boolean? = null,
    val btExtAdv: Boolean? = null,
    val thermalStatus: Int? = null,
    val names: List<String> = emptyList(),
    val aynPerf: String? = null,
    val aynFan: String? = null,
)

object SpecProbe {
    /** Read-only. Works as the app user too, where many files are not readable. */
    private val COMMON = """
T=; command -v timeout >/dev/null 2>&1 && T="timeout 8"
for k in ro.product.model ro.product.manufacturer ro.product.brand ro.product.device ro.product.name ro.build.display.id ro.build.version.release ro.build.version.sdk ro.build.id ro.build.version.security_patch ro.vendor.build.security_patch ro.boot.slot_suffix ro.soc.model ro.soc.manufacturer ro.board.platform ro.boot.verifiedbootstate ro.boot.vbmeta.device_state ro.boot.flash.locked ro.build.type ro.product.cpu.abilist ro.product.cpu.abilist32 bluetooth.profile.bap.unicast.client.enabled bluetooth.profile.bap.broadcast.source.enabled; do echo "prop.¤k=¤(getprop ¤k 2>/dev/null)"; done
echo "scrub=¤(getprop ro.serialno 2>/dev/null)"
echo "scrub=¤(getprop ro.boot.serialno 2>/dev/null)"
for f in machine soc_id family revision; do echo "soc0.¤f=¤(cat /sys/devices/soc0/¤f 2>/dev/null)"; done
echo "cpus=¤(cat /sys/devices/system/cpu/possible 2>/dev/null)"
for p in /sys/devices/system/cpu/cpufreq/policy*; do [ -d "¤p" ] && echo "cpupol=¤(cat ¤p/related_cpus 2>/dev/null)|¤(cat ¤p/cpuinfo_min_freq 2>/dev/null)|¤(cat ¤p/cpuinfo_max_freq 2>/dev/null)|¤(cat ¤p/scaling_governor 2>/dev/null)"; done
grep -E '^(processor|CPU implementer|CPU part)' /proc/cpuinfo 2>/dev/null | sed -e 's/[[:space:]]*:[[:space:]]*/=/' -e 's/^/ci./'
echo "cpufeat=¤(grep -m1 '^Features' /proc/cpuinfo 2>/dev/null | cut -d: -f2)"
K=/sys/class/kgsl/kgsl-3d0
for f in gpu_model max_clock_mhz freq_table_mhz max_gpuclk; do echo "kgsl.¤f=¤(cat ¤K/¤f 2>/dev/null)"; done
grep -E '^(MemTotal|SwapTotal):' /proc/meminfo 2>/dev/null | sed -e 's/:[[:space:]]*/=/' -e 's/^/mem./'
tail -n +2 /proc/swaps 2>/dev/null | while read n t s u r; do echo "swap=¤t|¤s|¤{n##*/}"; done
echo "ddrmax=¤(cat /sys/devices/system/cpu/bus_dcvs/DDR/hw_max_freq 2>/dev/null)"
for b in /sys/block/sd*; do [ -e "¤b/size" ] && echo "lun=¤(cat ¤b/size 2>/dev/null)|¤(cat ¤b/device/vendor 2>/dev/null)|¤(cat ¤b/device/model 2>/dev/null)"; done
for b in /sys/block/mmcblk*; do [ -e "¤b/device/type" ] && echo "mmc=¤(cat ¤b/device/type 2>/dev/null)|¤(cat ¤b/size 2>/dev/null)"; done
for u in /sys/devices/platform/soc/*.ufshc /sys/devices/platform/*.ufshc; do [ -d "¤u/device_descriptor" ] || continue; echo "ufs.spec=¤(cat ¤u/device_descriptor/specification_version 2>/dev/null)"; echo "ufs.life=¤(cat ¤u/health_descriptor/life_time_estimation_a 2>/dev/null)|¤(cat ¤u/health_descriptor/life_time_estimation_b 2>/dev/null)"; break; done
echo "mmchost=¤(ls /sys/class/mmc_host 2>/dev/null | wc -l)"
B=/sys/class/power_supply/battery
for f in charge_full_design charge_full cycle_count voltage_max technology health; do echo "bat.¤f=¤(cat ¤B/¤f 2>/dev/null)"; done
echo "usbtype=¤(cat /sys/class/power_supply/*/usb_type 2>/dev/null | tr '\n' ' ')"
echo "pd=¤(cat /sys/class/typec/port0/usb_power_delivery_revision 2>/dev/null)"
echo "typec=¤(cat /sys/class/typec/port0/usb_typec_revision 2>/dev/null)"
echo "udc=¤(cat /sys/class/udc/*/maximum_speed 2>/dev/null | head -n 1)"
echo "uname=¤(uname -r 2>/dev/null)"
echo "pagesize=¤(getconf PAGESIZE 2>/dev/null)"
echo "kcfg.lines=¤(zcat /proc/config.gz 2>/dev/null | wc -l)"
zcat /proc/config.gz 2>/dev/null | grep -E '^CONFIG_(ARM64_VA_BITS|USER_NS|NTSYNC|HZ)=' | sed 's/^/kcfg./'
for d in /dev/ntsync /dev/kvm /dev/fastrpc-cdsp /dev/adsprpc-smd; do [ -e "¤d" ] && echo "dev=¤d"; done
echo "selinux=¤(getenforce 2>/dev/null)"
for r in /sys/class/remoteproc/remoteproc*; do [ -e "¤r/name" ] && echo "rproc=¤(cat ¤r/name 2>/dev/null)|¤(cat ¤r/state 2>/dev/null)"; done
for z in /sys/class/thermal/thermal_zone*; do [ -e "¤z/type" ] || continue; i=0; tp=; while [ -e "¤z/trip_point_¤{i}_temp" ]; do tp="¤tp,¤(cat ¤z/trip_point_¤{i}_type 2>/dev/null):¤(cat ¤z/trip_point_¤{i}_temp 2>/dev/null)"; i=¤((i+1)); done; echo "tz=¤(cat ¤z/type 2>/dev/null)|¤(cat ¤z/temp 2>/dev/null)|¤tp"; done
""".replace('¤', '$')

    /** Root only: commands the app user is not allowed to use (dumpsys, settings, wm, magisk). */
    private val ROOT = """
wm size 2>/dev/null | sed 's/^/wm=/'
wm density 2>/dev/null | sed 's/^/wm=/'
echo "panel=¤(tr ' ' '\n' < /proc/cmdline 2>/dev/null | grep -m1 'dsi_display0=' | cut -d= -f2)"
¤T dumpsys wifi 2>/dev/null | grep -o -E 'Ieee80211(n|ac|ax|be)Enabled = (true|false)|wifi_native_supported_sta_bands=[0-9]+' | sort -u | sed 's/^/wifi=/'
¤T dumpsys thermalservice 2>/dev/null | grep -o -E 'TemperatureThreshold\{mType=[0-3], mName=[A-Za-z0-9_-]+, mHotThrottlingThresholds=\[[^]]*\]' | sort -u | sed 's/^/hal=/'
echo "scrub=¤(settings get global device_name 2>/dev/null)"
echo "scrub=¤(settings get secure bluetooth_name 2>/dev/null)"
echo "ayn.perf=¤(settings get system performance_mode 2>/dev/null)"
echo "ayn.fan=¤(settings get system fan_mode 2>/dev/null)"
echo "magisk=¤(magisk -v 2>/dev/null)"
echo "magiskcode=¤(magisk -V 2>/dev/null)"
m=/data/adb/modules/${Tools.MODULE_ID}; if [ -d ¤m ]; then if [ -f ¤m/remove ]; then s=removing; elif [ -f ¤m/disable ]; then s=disabled; else s=on; fi; else s=none; fi; echo "npumod=¤s"
""".replace('¤', '$')

    suspend fun script(root: Boolean): Raw = withContext(Dispatchers.IO) {
        val r = if (root) Shell.su(COMMON + ROOT, 60_000) else Shell.sh(COMMON, 40_000)
        Raw(r.out.lines())
    }

    suspend fun api(ctx: Context, rooted: Boolean): ApiFacts = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val am = ctx.getSystemService(ActivityManager::class.java)
        val gl = glStrings()
        val feats = runCatching { pm.systemAvailableFeatures.toList() }.getOrDefault(emptyList())
        val vk = feats.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }?.version
        val glEs = runCatching { am!!.deviceConfigurationInfo.reqGlEsVersion }.getOrNull()?.takeIf { it > 0 }
        val mem = runCatching { ActivityManager.MemoryInfo().also { am!!.getMemoryInfo(it) }.totalMem }.getOrNull()
        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val sm = ctx.getSystemService(StorageManager::class.java)
        val disp = displayFacts(ctx)
        val bat = batteryFacts(ctx)
        val wifi = ctx.applicationContext.getSystemService(WifiManager::class.java)
        val bt = runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter }.getOrNull()
        val btOn = runCatching { bt?.isEnabled() }.getOrNull()
        val cr = ctx.contentResolver
        ApiFacts(
            pageSize = runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) }.getOrNull(),
            glVendor = gl?.get(0), glRenderer = gl?.get(1), glVersion = gl?.get(2),
            glEs = glEs?.let { "${it shr 16}.${it and 0xffff}" },
            vulkan = vk?.let { "${it ushr 22}.${(it ushr 12) and 0x3ff}" },
            totalMem = mem,
            storageTotal = runCatching { ctx.getSystemService(StorageStatsManager::class.java)!!.getTotalBytes(StorageManager.UUID_DEFAULT) }.getOrNull(),
            dataTotal = stat?.totalBytes, dataFree = stat?.availableBytes,
            cardMounted = runCatching { sm!!.storageVolumes.any { it.isRemovable && it.state == Environment.MEDIA_MOUNTED } }.getOrNull(),
            width = disp.width, height = disp.height, rates = disp.rates, hdrTypes = disp.hdrTypes, maxNits = disp.maxNits,
            wideColor = disp.wideColor, density = disp.density, densityDefault = disp.densityDefault, inches = disp.inches,
            batLevel = bat.level, batStatus = bat.status, batPlugged = bat.plugged, batTemp = bat.temp,
            batCounter = bat.counter, batProfile = bat.profile,
            wifiStd = listOf(WIFI_N, WIFI_AC, WIFI_AX, WIFI_BE).associateWith { s ->
                runCatching { wifi?.isWifiStandardSupported(s) }.getOrNull()
            },
            wifi5 = runCatching { wifi?.is5GHzBandSupported() }.getOrNull(),
            wifi6g = runCatching { wifi?.is6GHzBandSupported() }.getOrNull(),
            features = feats.mapNotNull { it.name }.toSet(),
            btOn = btOn,
            btLeAudio = if (btOn == true && Build.VERSION.SDK_INT >= 33) runCatching { bt?.isLeAudioSupported() == BluetoothStatusCodes.FEATURE_SUPPORTED }.getOrNull() else null,
            btLe2m = if (btOn == true) runCatching { bt?.isLe2MPhySupported() }.getOrNull() else null,
            btLeCoded = if (btOn == true) runCatching { bt?.isLeCodedPhySupported() }.getOrNull() else null,
            btExtAdv = if (btOn == true) runCatching { bt?.isLeExtendedAdvertisingSupported() }.getOrNull() else null,
            thermalStatus = runCatching { ctx.getSystemService(PowerManager::class.java)!!.currentThermalStatus }.getOrNull(),
            names = listOfNotNull(
                runCatching { Settings.Global.getString(cr, Settings.Global.DEVICE_NAME) }.getOrNull(),
                runCatching { Settings.Secure.getString(cr, "bluetooth_name") }.getOrNull(),
            ),
            aynPerf = if (rooted) null else runCatching { Settings.System.getString(cr, "performance_mode") }.getOrNull(),
            aynFan = if (rooted) null else runCatching { Settings.System.getString(cr, "fan_mode") }.getOrNull(),
        )
    }

    const val WIFI_N = ScanResult.WIFI_STANDARD_11N
    const val WIFI_AC = ScanResult.WIFI_STANDARD_11AC
    const val WIFI_AX = ScanResult.WIFI_STANDARD_11AX
    const val WIFI_BE = ScanResult.WIFI_STANDARD_11BE

    /** GL vendor, renderer and version string (the Adreno one carries the driver version) from a 1x1 offscreen context. */
    private fun glStrings(): List<String?>? = runCatching {
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        check(EGL14.eglInitialize(dpy, v, 0, v, 1))
        val cfgs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        val attrs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE,
        )
        check(EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, n, 0) && n[0] > 0)
        val cfg = cfgs[0]
        val ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val surf = EGL14.eglCreatePbufferSurface(dpy, cfg, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        try {
            check(EGL14.eglMakeCurrent(dpy, surf, surf, ctx))
            listOf(GLES20.glGetString(GLES20.GL_VENDOR), GLES20.glGetString(GLES20.GL_RENDERER), GLES20.glGetString(GLES20.GL_VERSION))
        } finally {
            // No eglTerminate: the display is shared with the app's own drawing.
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(dpy, surf)
            EGL14.eglDestroyContext(dpy, ctx)
        }
    }.getOrNull()

    private class Disp(
        val width: Int? = null, val height: Int? = null, val rates: List<Float> = emptyList(), val hdrTypes: List<Int> = emptyList(),
        val maxNits: Float? = null, val wideColor: Boolean? = null, val density: Int? = null, val densityDefault: Int? = null,
        val inches: Double? = null,
    )

    @Suppress("DEPRECATION")
    private fun displayFacts(ctx: Context): Disp = runCatching {
        val d = ctx.getSystemService(DisplayManager::class.java)!!.getDisplay(Display.DEFAULT_DISPLAY)
        val mode = d.mode
        val w = mode.physicalWidth
        val h = mode.physicalHeight
        val rates = d.supportedModes.filter { it.physicalWidth == w && it.physicalHeight == h }
            .map { Math.round(it.refreshRate * 10) / 10f }.distinct().sortedDescending()
        val caps = d.hdrCapabilities
        val types = (if (Build.VERSION.SDK_INT >= 34) mode.supportedHdrTypes else caps?.supportedHdrTypes)?.toList().orEmpty()
        val m = DisplayMetrics()
        d.getRealMetrics(m)
        val inches = if (m.xdpi > 0 && m.ydpi > 0) Math.hypot(w / m.xdpi.toDouble(), h / m.ydpi.toDouble()) else null
        Disp(
            width = w, height = h, rates = rates, hdrTypes = types.distinct().sorted(),
            maxNits = caps?.desiredMaxLuminance?.takeIf { it > 0 && !it.isNaN() },
            wideColor = d.isWideColorGamut(), density = m.densityDpi, densityDefault = DisplayMetrics.DENSITY_DEVICE_STABLE,
            inches = inches?.takeIf { it in 2.0..40.0 },
        )
    }.getOrDefault(Disp())

    private class Bat(
        val level: Int? = null, val status: Int? = null, val plugged: Int? = null, val temp: Float? = null,
        val counter: Long? = null, val profile: Double? = null,
    )

    private fun batteryFacts(ctx: Context): Bat {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val i = runCatching {
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(null, filter, Context.RECEIVER_NOT_EXPORTED) else ctx.registerReceiver(null, filter)
        }.getOrNull()
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val level = i?.let {
            val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (l >= 0 && s > 0) l * 100 / s else null
        }
        val counter = runCatching { bm!!.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).toLong() }.getOrNull()
            ?.takeIf { it > 0 && it != Int.MIN_VALUE.toLong() }
        val profile = runCatching {
            val c = Class.forName("com.android.internal.os.PowerProfile")
            val o = c.getConstructor(Context::class.java).newInstance(ctx)
            c.getMethod("getBatteryCapacity").invoke(o) as Double
        }.getOrNull()?.takeIf { it > 100 }
        return Bat(
            level = level,
            status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)?.takeIf { it >= 0 },
            plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)?.takeIf { it >= 0 },
            temp = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.let { it / 10f },
            counter = counter,
            profile = profile,
        )
    }

    fun exists(path: String) = runCatching { File(path).exists() }.getOrDefault(false)
}
