package com.the412banner.odin3tools.core.spec

import com.the412banner.odin3tools.core.Tools
import com.the412banner.odin3tools.core.RootVia
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Turns the raw reads into the sheet. Every text passes through [Privacy]. */
object SpecBuilder {

    fun build(raw: Raw, api: ApiFacts, rootVia: RootVia, time: Long): SpecSheet {
        val rooted = rootVia != RootVia.NONE
        val identity = listOf(api.model, api.manufacturer, api.brand, api.device, api.product, api.display) +
            listOfNotNull(raw.prop("ro.product.model"), raw.prop("ro.product.manufacturer"), raw.prop("ro.product.device"))
        val p = Privacy(raw.all("scrub") + api.names, identity)
        val b = Parts(raw, api, rooted, rootVia, time)

        val sections = listOf(
            b.device(), b.chip(), b.memory(), b.storage(), b.display(), b.battery(), b.connectivity(),
            b.system(), b.npuRoot(),
        ).map { s -> SpecSection(s.title, s.rows.map { r -> r.copy(key = p.clean(r.key), value = r.value?.let(p::clean)) }) }
        val thermal = b.thermal().let { t ->
            t.copy(parts = t.parts.map { it.copy(part = p.clean(it.part)) }, hal = t.hal.map { p.clean(it.first) to p.clean(it.second) })
        }
        return SpecSheet(
            title = p.clean(b.title),
            model = p.clean(api.model),
            time = time,
            rooted = rooted,
            rootLabel = rootVia.label,
            pills = b.pills().map(p::clean),
            facts = b.facts().map { it.copy(value = p.clean(it.value), detail = it.detail?.let(p::clean)) },
            sections = sections,
            thermal = thermal,
        )
    }

    private class Parts(val raw: Raw, val api: ApiFacts, val rooted: Boolean, val via: RootVia, val time: Long) {
        val rows = ArrayList<SpecRow>()

        fun row(key: String, value: String?, mark: Mark = Mark.NONE, rootOnly: Boolean = false, optional: Boolean = false) {
            val v = value?.trim()?.ifBlank { null }
            if (v == null && optional) return
            rows.add(SpecRow(key, v, if (v == null) Mark.NONE else mark, rootOnly))
        }

        fun section(title: String, block: () -> Unit): SpecSection {
            rows.clear()
            block()
            return SpecSection(title, rows.toList())
        }

        // ------------------------------------------------------------------ values used in several places

        val maker = brandName(raw.prop("ro.product.manufacturer") ?: api.manufacturer)
        val model = raw.prop("ro.product.model") ?: api.model
        val title = if (model.startsWith(maker, true)) model else "$maker $model"

        val socModel = raw.one("soc0.machine") ?: raw.prop("ro.soc.model") ?: api.socModel?.takeIf { it.isNotBlank() && it != "unknown" }
        val socName = socModel?.let { m -> SOCS.entries.firstOrNull { m.equals(it.key, true) }?.value }

        data class Cluster(val cpus: List<Int>, val minKhz: Long, val maxKhz: Long, val gov: String?, val core: String?)

        val clusters: List<Cluster> by lazy {
            val parts = cpuParts()
            raw.all("cpupol").mapNotNull { l ->
                val f = l.split('|')
                val cpus = f.getOrNull(0)?.trim()?.split(Regex("\\s+"))?.mapNotNull { it.toIntOrNull() }.orEmpty()
                val max = f.getOrNull(2)?.trim()?.toLongOrNull() ?: return@mapNotNull null
                if (cpus.isEmpty()) return@mapNotNull null
                Cluster(cpus, f.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L, max, f.getOrNull(3)?.trim()?.ifBlank { null },
                    cpus.mapNotNull { parts[it] }.distinct().joinToString(" / ").ifBlank { null })
            }.sortedBy { it.maxKhz }
        }
        val coreCount = clusters.sumOf { it.cpus.size }.takeIf { it > 0 }
            ?: raw.one("cpus")?.substringAfter('-')?.toIntOrNull()?.plus(1)
            ?: api.cores.takeIf { it > 0 }
        val topGhz = clusters.maxOfOrNull { it.maxKhz }?.let { ghz(it) }

        /** cpu number -> core name, from the processor / CPU implementer / CPU part lines. */
        fun cpuParts(): Map<Int, String> {
            val out = HashMap<Int, String>()
            var cpu = -1
            var impl: String? = null
            for ((k, v) in raw.entries) {
                when (k) {
                    "ci.processor" -> { cpu = v.toIntOrNull() ?: -1; impl = null }
                    "ci.CPU implementer" -> impl = v.lowercase()
                    "ci.CPU part" -> if (cpu >= 0) {
                        val key = "${impl ?: "?"}:${v.lowercase()}"
                        out[cpu] = CORES[key] ?: "core $key"
                    }
                }
            }
            return out
        }

        val gpuName: String? = raw.one("kgsl.gpu_model")?.let { m -> Regex("(?i)adreno\\s*(\\d+)").find(m)?.let { "Adreno ${it.groupValues[1]}" } ?: m }
            ?: api.glRenderer?.replace("(TM)", "")?.replace(Regex("\\s+"), " ")?.trim()
        val gpuMhz: Int? = raw.one("kgsl.max_clock_mhz")?.toIntOrNull()?.takeIf { it > 0 }
            ?: raw.one("kgsl.max_gpuclk")?.toLongOrNull()?.let { (it / 1_000_000).toInt() }?.takeIf { it > 0 }
        val gpuSteps = raw.one("kgsl.freq_table_mhz")?.trim()?.split(Regex("\\s+"))?.count { it.toIntOrNull() != null }?.takeIf { it > 0 }
        val driver: String? = api.glVersion?.let { v ->
            val q = Regex("V@0*([0-9.]+)").find(v)?.groupValues?.get(1)
            val date = Regex("Date:(\\d{2})/(\\d{2})/(\\d{2})").find(v)?.groupValues?.let { "20${it[3]}-${it[1]}-${it[2]}" }
            when {
                q != null -> "Qualcomm $q" + (date?.let { " ($it)" } ?: "")
                else -> v.replace(Regex("^OpenGL ES [0-9.]+\\s*"), "").ifBlank { null }
            }
        }

        val memKb = raw.one("mem.MemTotal")?.substringBefore(' ')?.toLongOrNull()
        val memBytes = memKb?.times(1024) ?: api.totalMem
        val ramGb = memBytes?.let { b -> STEPS_RAM.firstOrNull { it >= b / GIB * 0.98 } ?: (b / GIB).roundToInt() }
        val ddrMhz = raw.one("ddrmax")?.toLongOrNull()?.let { (it / 1000).toInt() }?.takeIf { it > 0 }
        val ddrType = ddrMhz?.let {
            when {
                it >= 4200 -> "LPDDR5X class"
                it >= 3000 -> "LPDDR5 class"
                it >= 1800 -> "LPDDR4X class"
                else -> null
            }
        }
        val swaps: List<Pair<String, Long>> = raw.all("swap").mapNotNull { l ->
            val f = l.split('|')
            val kb = f.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
            val name = f.getOrNull(2).orEmpty()
            (if (name.startsWith("zram")) "zram" else if (f[0] == "file") "swap file" else "swap") to kb
        }
        val swapText = if (swaps.isEmpty()) {
            raw.one("mem.SwapTotal")?.substringBefore(' ')?.toLongOrNull()?.let { if (it == 0L) "none" else gibText(it * 1024) }
        } else swaps.joinToString(" + ") { "${it.first} ${gibText(it.second * 1024)}" }

        val luns = raw.all("lun").map { it.split('|') }
        val internalBytes = luns.sumOf { (it.getOrNull(0)?.trim()?.toLongOrNull() ?: 0L) * 512 }.takeIf { it > 0 }
            ?: raw.all("mmc").firstOrNull { it.startsWith("MMC|") }?.substringAfter('|')?.toLongOrNull()?.times(512)
        val storageGb: Long? = internalBytes?.let { b -> STEPS_STORAGE.firstOrNull { it >= b / 1e9 * 0.98 } }
            ?: api.storageTotal?.let { (it / 1_000_000_000L) }
        val ufs: String? = raw.one("ufs.spec")?.removePrefix("0x")?.toIntOrNull(16)?.let { v -> "UFS ${(v shr 8) and 0xff}.${(v shr 4) and 0xf}" }
            ?: if (raw.all("mmc").any { it.startsWith("MMC|") }) "eMMC" else null
        val storageChip = luns.firstOrNull()?.let { l ->
            listOfNotNull(l.getOrNull(1)?.trim()?.let { brandName(it) }, l.getOrNull(2)?.trim()).joinToString(" ").ifBlank { null }
        }
        val card = raw.all("mmc").firstOrNull { it.startsWith("SD|") }?.substringAfter('|')?.toLongOrNull()?.times(512)

        val resolution: String? = if (api.width != null && api.height != null) "${api.width} × ${api.height}"
        else raw.all("wm").firstOrNull { it.startsWith("Physical size:") }?.substringAfter(':')?.trim()?.replace("x", " × ")
        val hdrNames = api.hdrTypes.mapNotNull { HDR[it] }
        val rates = api.rates.joinToString(" / ") { fmt(it) }.ifBlank { null }?.plus(" Hz")

        val designMah = raw.one("bat.charge_full_design")?.toLongOrNull()?.let { (it / 1000).toInt() }?.takeIf { it > 100 }
        val fullMah = raw.one("bat.charge_full")?.toLongOrNull()?.let { (it / 1000).toInt() }?.takeIf { it > 100 }
        val estMah: Int? = api.batProfile?.roundToInt()
            ?: if (api.batCounter != null && (api.batLevel ?: 0) >= 20) (api.batCounter / 1000.0 * 100 / api.batLevel!!).roundToInt() else null
        val usbType = raw.one("usbtype").orEmpty()
        val charging: String? = run {
            val pd = raw.one("pd")?.takeIf { it.isNotBlank() && it != "0.0" }
            val hasPd = pd != null || Regex("\\bPD\\b").containsMatchIn(usbType)
            if (!hasPd) null else listOfNotNull(
                "USB PD" + (pd?.let { " $it" } ?: ""),
                if (usbType.contains("PD_PPS")) "PPS" else null,
            ).joinToString(" · ")
        }

        val wifiStd: String? = run {
            val w = raw.all("wifi")
            val be = w.any { it == "Ieee80211beEnabled = true" } || api.wifiStd[SpecProbe.WIFI_BE] == true
            val ax = w.any { it == "Ieee80211axEnabled = true" } || api.wifiStd[SpecProbe.WIFI_AX] == true
            when {
                be -> "Wi-Fi 7 (802.11be)"
                ax && sixGhz == true -> "Wi-Fi 6E (802.11ax)"
                ax -> "Wi-Fi 6 (802.11ax)"
                api.wifiStd[SpecProbe.WIFI_AC] == true -> "Wi-Fi 5 (802.11ac)"
                api.wifiStd[SpecProbe.WIFI_N] == true -> "Wi-Fi 4 (802.11n)"
                else -> null
            }
        }
        val bandMask: Int? get() = raw.all("wifi").firstOrNull { it.startsWith("wifi_native_supported_sta_bands=") }?.substringAfter('=')?.toIntOrNull()
        val sixGhz: Boolean? get() = bandMask?.let { it and 8 != 0 } ?: api.wifi6g
        val bands: String? get() = bandMask?.let { m ->
            listOfNotNull(if (m and 1 != 0) "2.4" else null, if (m and 6 != 0) "5" else null, if (m and 8 != 0) "6" else null, if (m and 16 != 0) "60" else null)
                .joinToString(" / ").ifBlank { null }?.plus(" GHz")
        } ?: if (api.wifi5 != null || api.wifi6g != null) {
            listOfNotNull("2.4", if (api.wifi5 == true) "5" else null, if (api.wifi6g == true) "6" else null).joinToString(" / ") + " GHz"
        } else null

        val leAudio = api.btLeAudio == true || raw.prop("bluetooth.profile.bap.unicast.client.enabled") == "true"
        val btVersion: String? = when {
            !api.features.contains("android.hardware.bluetooth") && api.features.isNotEmpty() -> "none"
            leAudio -> "5.2 or newer (has LE Audio)"
            api.btExtAdv == true || api.btLe2m == true || api.btLeCoded == true -> "5.0 or newer"
            api.btOn == false -> "unknown while Bluetooth is off"
            else -> null
        }

        val npuState: String? = run {
            val procs = raw.all("rproc")
            val cdsp = procs.firstOrNull { it.substringBefore('|').contains("cdsp", true) }
            when {
                cdsp != null -> cdsp.substringAfter('|').ifBlank { null }
                procs.isNotEmpty() -> "not present"
                else -> null
            }
        }
        val fastrpc = raw.all("dev").contains(Tools.RPC_NODE) || SpecProbe.exists(Tools.RPC_NODE)
        val ntsync = raw.all("dev").contains("/dev/ntsync") || SpecProbe.exists("/dev/ntsync")
        val magisk = raw.one("magisk")?.substringBefore(':')?.ifBlank { null }
        val magiskCode = raw.one("magiskcode")?.toIntOrNull()
        val rootText: String = when {
            via == RootVia.AYN -> "AYN root (pservice)" + (magisk?.let { " · Magisk $it installed" } ?: "")
            magisk != null -> "Magisk $magisk" + (magiskCode?.let { " ($it)" } ?: "")
            rooted -> "su"
            else -> "not available to this app"
        }
        val selinux = raw.one("selinux")
        val vbState = raw.prop("ro.boot.verifiedbootstate")
        val vbmeta = raw.prop("ro.boot.vbmeta.device_state")
        val patch = raw.prop("ro.build.version.security_patch") ?: api.patch
        val patchMonths: Int? = runCatching {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch)!!.time
            ((time - d) / (30.44 * 86_400_000)).toInt()
        }.getOrNull()

        // ------------------------------------------------------------------ sections

        fun device() = section("Device & firmware") {
            row("Device", title)
            row("Codename", listOfNotNull(raw.prop("ro.product.device") ?: api.device, raw.prop("ro.board.platform")?.let { "platform $it" }).distinct().joinToString(" · "))
            row("Firmware", raw.prop("ro.build.display.id") ?: api.display)
            row("Android", "${raw.prop("ro.build.version.release") ?: api.release} (API ${raw.prop("ro.build.version.sdk") ?: api.sdk}) · ${raw.prop("ro.build.id") ?: api.buildId}")
            row("Build type", raw.prop("ro.build.type"), optional = true)
            row("Update slot", raw.prop("ro.boot.slot_suffix")?.removePrefix("_")?.uppercase()?.let { "A/B · running $it" }, optional = true)
            val abi32 = raw.prop("ro.product.cpu.abilist32")
            row("Apps", if ((abi32 == null && api.abis32 == 0) || abi32 == "") "64-bit only" else "64-bit + 32-bit")
        }

        fun chip() = section("Chip") {
            row("SoC", listOfNotNull(socModel, socName).joinToString(" · ").ifBlank { null })
            row("SoC id", listOfNotNull(raw.one("soc0.soc_id")?.let { "id $it" }, raw.one("soc0.revision")?.let { "rev $it" }, raw.one("soc0.family"))
                .joinToString(" · "), optional = true)
            row("CPU", cpuSummary())
            clusters.forEach { c ->
                row("CPU ${range(c.cpus)}", listOfNotNull(c.core, "${"%.2f".format(Locale.US, c.minKhz / 1e6)}–${ghz(c.maxKhz)}", c.gov?.let { "governor $it" }).joinToString(" · "))
            }
            row("CPU features", cpuFeatures(), optional = true)
            row("GPU", gpuName?.let { n -> n + (gpuMhz?.let { " · up to $it MHz" } ?: "") + (gpuSteps?.let { " ($it steps)" } ?: "") })
            row("GPU driver", driver)
            row("Graphics APIs", listOfNotNull(api.vulkan?.let { "Vulkan $it" }, api.glEs?.let { "OpenGL ES $it" }).joinToString(" · "))
        }

        fun cpuSummary(): String? {
            if (clusters.isEmpty()) return coreCount?.let { "$it cores" }
            return "${coreCount} cores: " + clusters.reversed().joinToString(" + ") { "${it.cpus.size} × ${ghz(it.maxKhz)}" }
        }

        fun cpuFeatures(): String? {
            val f = raw.one("cpufeat")?.trim()?.split(Regex("\\s+"))?.toSet() ?: return null
            val shown = listOf("sve", "sve2", "sme", "i8mm", "bf16", "sha3", "sha512", "atomics", "bti", "paca").filter { it in f }
            return (shown.map { if (it == "paca") "pac" else it } + if ("sve" !in f) listOf("no SVE") else emptyList()).joinToString(" · ").ifBlank { null }
        }

        fun memory() = section("Memory") {
            row("RAM", ramGb?.let { g -> "$g GB" + (memBytes?.let { " · ${gibText(it)} usable" } ?: "") })
            row("RAM type", ddrType?.let { "$it, up to $ddrMhz MHz" } ?: ddrMhz?.let { "up to $it MHz" }, rootOnly = true)
            row("Swap", swapText)
        }

        fun storage() = section("Storage") {
            row("Internal", listOfNotNull(storageGb?.let { sizeText(it) }, ufs).joinToString(" ").ifBlank { null })
            row("Chip", storageChip, rootOnly = true)
            val life = raw.one("ufs.life")?.split('|')?.mapNotNull { it.removePrefix("0x").toIntOrNull(16) }?.filter { it in 1..11 }?.maxOrNull()
            row("Wear", life?.let { if (it == 11) "past its rated life" else "${(it - 1) * 10}–${it * 10} % used" },
                mark = if (life == null) Mark.NONE else if (life >= 11) Mark.BAD else if (life >= 8) Mark.WARN else Mark.GOOD,
                rootOnly = true, optional = ufs == "eMMC")
            row("Data partition", if (api.dataTotal != null && api.dataFree != null) "${gbText(api.dataTotal)} · ${gbText(api.dataFree)} free" else null)
            row("microSD", when {
                card != null -> "card in · ${sizeText(STEPS_STORAGE.firstOrNull { it >= card / 1e9 * 0.98 } ?: (card / 1_000_000_000L))}"
                api.cardMounted == true -> "card in"
                (raw.one("mmchost")?.toIntOrNull() ?: 0) > 0 -> "slot · no card"
                else -> null
            }, optional = true)
        }

        fun display() = section("Display") {
            row("Resolution", resolution)
            row("Size", api.inches?.let { "~${"%.1f".format(Locale.US, it)}″ (from the reported dpi)" }, optional = true)
            row("Refresh rates", rates)
            row("HDR", if (hdrNames.isEmpty()) (if (api.width != null) "no" else null)
            else hdrNames.joinToString(" · ") + (api.maxNits?.let { " · ${it.roundToInt()} nits" } ?: ""),
                mark = if (hdrNames.isEmpty()) Mark.NONE else Mark.GOOD)
            row("Wide colour", api.wideColor?.let { if (it) "yes" else "no" })
            val wm = raw.all("wm")
            val phys = wm.firstOrNull { it.startsWith("Physical density:") }?.substringAfter(':')?.trim()
            val over = wm.firstOrNull { it.startsWith("Override density:") }?.substringAfter(':')?.trim()
            row("Density", when {
                phys != null -> (over ?: phys) + " dpi" + (if (over != null && over != phys) " (default $phys)" else "")
                api.density != null -> "${api.density} dpi" + (api.densityDefault?.takeIf { it > 0 && it != api.density }?.let { " (default $it)" } ?: "")
                else -> null
            })
            row("Panel", panelText(raw.one("panel")), rootOnly = true, optional = !rooted)
        }

        fun battery() = section("Battery & USB") {
            row("Capacity", when {
                designMah != null -> "${n(designMah)} mAh" + (fullMah?.takeIf { it != designMah }?.let { " (measured ${n(it)})" } ?: "")
                estMah != null -> "~${n(estMah)} mAh (Android estimate)"
                else -> null
            })
            row("Charge cycles", raw.one("bat.cycle_count")?.takeIf { (it.toIntOrNull() ?: -1) >= 0 }, rootOnly = true, optional = !rooted)
            row("Health", raw.one("bat.health"), optional = true)
            row("Max voltage", raw.one("bat.voltage_max")?.toLongOrNull()?.takeIf { it > 3_000_000 }?.let { "${fmt(it / 1e6f)} V" }, optional = true)
            row("Charging", charging, rootOnly = true)
            row("USB", listOfNotNull(usbSpeed(raw.one("udc")), raw.one("typec")?.ifBlank { null }?.let { "Type-C $it" }).joinToString(" · ").ifBlank { null }, rootOnly = true)
            row("Now", listOfNotNull(
                api.batLevel?.let { "$it %" },
                api.batStatus?.let { STATUS[it] },
                api.batTemp?.let { "${fmt(it)} °C" },
            ).joinToString(" · ").ifBlank { null })
        }

        fun connectivity() = section("Wireless") {
            row("Wi-Fi", wifiStd, mark = if (wifiStd?.startsWith("Wi-Fi 7") == true) Mark.GOOD else Mark.NONE, rootOnly = true)
            row("Wi-Fi bands", bands, rootOnly = true)
            row("Wi-Fi extras", listOfNotNull(
                "Direct".takeIf { "android.hardware.wifi.direct" in api.features },
                "Aware".takeIf { "android.hardware.wifi.aware" in api.features },
                "Passpoint".takeIf { "android.hardware.wifi.passpoint" in api.features },
                "RTT".takeIf { "android.hardware.wifi.rtt" in api.features },
            ).joinToString(" · "), optional = true)
            row("Bluetooth", btVersion, rootOnly = true)
            row("Bluetooth extras", listOfNotNull(
                "LE Audio".takeIf { leAudio },
                "Auracast broadcast".takeIf { raw.prop("bluetooth.profile.bap.broadcast.source.enabled") == "true" },
                "LE 2M".takeIf { api.btLe2m == true },
                "LE Coded".takeIf { api.btLeCoded == true },
            ).joinToString(" · "), optional = true)
        }

        fun system() = section("Kernel & security") {
            row("Kernel", raw.one("uname") ?: api.kernel.ifBlank { null })
            val page = raw.one("pagesize")?.toLongOrNull() ?: api.pageSize
            row("Page size", page?.let { "${it / 1024} KB" })
            val kcfg = (raw.one("kcfg.lines")?.toIntOrNull() ?: 0) > 0
            row("Kernel options", if (!kcfg) null else listOfNotNull(
                raw.one("kcfg.CONFIG_ARM64_VA_BITS")?.let { "VA $it-bit" },
                raw.one("kcfg.CONFIG_HZ")?.let { "HZ $it" },
            ).joinToString(" · ").ifBlank { null }, rootOnly = true, optional = rooted && !kcfg)
            row("ntsync", if (ntsync) "yes · /dev/ntsync" else if (raw.one("kcfg.CONFIG_NTSYNC") == "y") "built in" else if (kcfg || rooted) "no" else null,
                mark = if (ntsync) Mark.GOOD else Mark.NONE, rootOnly = true)
            row("User namespaces", if (!kcfg) null else if (raw.one("kcfg.CONFIG_USER_NS") == "y") "yes" else "no", rootOnly = true, optional = rooted && !kcfg)
            row("Security patch", patch.ifBlank { null }?.let { d -> d + (patchMonths?.takeIf { it >= 1 }?.let { " ($it months old)" } ?: "") },
                mark = if ((patchMonths ?: 0) > 6) Mark.WARN else Mark.NONE)
            raw.prop("ro.vendor.build.security_patch")?.takeIf { it != patch }?.let { row("Vendor patch", it) }
            row("Bootloader", when {
                vbmeta != null -> (if (vbmeta == "unlocked") "reports unlocked" else "reports locked") + (vbState?.let { " · verified boot $it" } ?: "")
                vbState != null -> "verified boot $vbState"
                else -> null
            }, mark = when (vbState) { "green" -> Mark.GOOD; "orange", "yellow" -> Mark.WARN; "red" -> Mark.BAD; else -> Mark.NONE }, rootOnly = true)
            row("SELinux", selinux, mark = when (selinux?.lowercase()) { "enforcing" -> Mark.GOOD; "permissive" -> Mark.WARN; else -> Mark.NONE }, rootOnly = true)
        }

        fun npuRoot() = section("NPU & root") {
            row("NPU (CDSP)", npuState?.let {
                when (it) { "running" -> "running"; "offline" -> "off"; "not present" -> "not present"; else -> it }
            }, mark = when (npuState) { "running" -> Mark.GOOD; null -> Mark.NONE; else -> Mark.WARN }, rootOnly = true)
            row(Tools.RPC_NODE, if (fastrpc) "present" else "missing", mark = if (fastrpc) Mark.GOOD else Mark.NONE)
            row("NPU module", raw.one("npumod")?.let { if (it == "none") "not installed" else it }, rootOnly = true, optional = !rooted)
            row("Root", rootText, mark = if (rooted) Mark.GOOD else Mark.NONE)
        }

        fun thermal(): ThermalInfo {
            val zones = raw.all("tz").mapNotNull { l ->
                val f = l.split('|')
                val type = f.getOrNull(0)?.trim().orEmpty()
                if (type.isEmpty()) return@mapNotNull null
                val trips = f.getOrNull(2).orEmpty().split(',').mapNotNull { t ->
                    val k = t.substringBefore(':', "").trim()
                    val v = t.substringAfter(':', "").trim().toIntOrNull()
                    if (k.isEmpty() || v == null) null else k to v
                }
                Zone(type, f.getOrNull(1)?.trim()?.toIntOrNull(), trips)
            }
            val valid = zones.filter { !NOT_TEMP.containsMatchIn(it.type) }
            fun limits(z: Zone, kind: String) = z.trips.filter { it.first == kind }.mapNotNull { celsius(it.second) }.filter { it in 30..124 }
            var count = 0
            val groups = LinkedHashMap<String, MutableList<Zone>>()
            for (z in valid) {
                val part = PARTS.firstOrNull { it.second.containsMatchIn(z.type) }?.first ?: "Other"
                groups.getOrPut(part) { ArrayList() }.add(z)
            }
            val parts = (PARTS.map { it.first } + "Other").mapNotNull { name ->
                val zs = groups[name] ?: return@mapNotNull null
                val slows = zs.flatMap { limits(it, "passive") }.distinct().sorted()
                val hot = zs.flatMap { limits(it, "hot") }.distinct().sorted()
                val crit = zs.flatMap { limits(it, "critical") }.distinct().sorted()
                count += zs.sumOf { z -> listOf("passive", "hot", "critical").sumOf { limits(z, it).size } }
                if (slows.isEmpty() && hot.isEmpty() && crit.isEmpty()) null else ThermalPart(name, zs.size, slows, hot, crit)
            }

            val hal = raw.all("hal").mapNotNull { l ->
                val type = Regex("mType=(\\d)").find(l)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                val vals = Regex("\\[([^\\]]*)]").find(l)?.groupValues?.get(1)?.split(',')?.map { it.trim().toFloatOrNull() } ?: return@mapNotNull null
                type to vals.mapIndexedNotNull { i, v -> if (v == null || v.isNaN() || i >= LEVELS.size || i == 0) null else ThermalLevel(LEVELS[i], v) }
            }
            val skin = hal.firstOrNull { it.first == 3 }?.second.orEmpty()
            val halRows = listOf(0 to "CPU", 1 to "GPU", 2 to "Battery").mapNotNull { (t, name) ->
                val texts = hal.filter { it.first == t }.map { (_, lv) -> lv.joinToString(" · ") { "${it.name} ${fmt(it.celsius)}" } }.distinct()
                if (texts.isEmpty()) null else name to texts.joinToString(" | ")
            }

            fun maxNow(re: Regex) = valid.filter { re.containsMatchIn(it.type) }.mapNotNull { z -> z.temp?.let { celsius(it) } }.filter { it in 1..150 }.maxOrNull()
            val now = listOfNotNull(
                maxNow(PARTS[0].second)?.let { "CPU max $it °C" },
                maxNow(PARTS[1].second)?.let { "GPU max $it °C" },
                api.batTemp?.let { "battery ${fmt(it)} °C" },
            ).joinToString(" · ").ifBlank { null }
            val aynPerf = raw.one("ayn.perf")?.takeIf { it != "null" } ?: api.aynPerf
            val aynFan = raw.one("ayn.fan")?.takeIf { it != "null" } ?: api.aynFan
            val extra = listOfNotNull(
                aynPerf?.let { "AYN performance mode" to it },
                aynFan?.let { "AYN fan mode" to it },
            )
            return ThermalInfo(
                zones = zones.size, limits = count, parts = parts, skin = skin, hal = halRows + extra, now = now,
                status = api.thermalStatus?.let { THERMAL_STATUS.getOrNull(it) },
            )
        }

        // ------------------------------------------------------------------ preview + pills

        fun facts(): List<SpecFact> = listOf(
            SpecFact(FactKind.CHIP, "Chip", socModel ?: "unknown", socName),
            SpecFact(FactKind.CPU, "CPU", listOfNotNull(coreCount?.let { "$it cores" }, topGhz).joinToString(" · ").ifBlank { "unknown" },
                clusters.reversed().joinToString(" + ") { "${it.cpus.size}× ${ghz(it.maxKhz)}" }.ifBlank { null }),
            SpecFact(FactKind.GPU, "GPU", gpuName ?: "unknown", listOfNotNull(gpuMhz?.let { "$it MHz" }, driver).joinToString(" · ").ifBlank { null }),
            SpecFact(FactKind.RAM, "RAM", ramGb?.let { "$it GB" } ?: "unknown", listOfNotNull(ddrType, swapText?.takeIf { it != "none" }?.let { "swap $it" }).joinToString(" · ").ifBlank { null }),
            SpecFact(FactKind.STORAGE, "Storage", storageGb?.let { sizeText(it) } ?: "unknown",
                listOfNotNull(ufs, api.dataFree?.let { "${gbText(it)} free" }).joinToString(" · ").ifBlank { null }),
            SpecFact(FactKind.DISPLAY, "Display", resolution ?: "unknown",
                listOfNotNull(api.rates.firstOrNull()?.let { "${fmt(it)} Hz" }, hdrNames.firstOrNull(), api.inches?.let { "${"%.1f".format(Locale.US, it)}″" })
                    .joinToString(" · ").ifBlank { null }),
            SpecFact(FactKind.BATTERY, "Battery", (designMah ?: estMah)?.let { (if (designMah == null) "~" else "") + "${n(it)} mAh" } ?: "unknown",
                listOfNotNull(charging, api.batLevel?.let { "$it %" }).joinToString(" · ").ifBlank { null }),
            SpecFact(FactKind.ANDROID, "Android", "Android ${raw.prop("ro.build.version.release") ?: api.release}",
                "patch $patch", if ((patchMonths ?: 0) > 6) Mark.WARN else Mark.NONE),
            SpecFact(FactKind.NPU, "NPU", when (npuState) { null -> if (rooted) "unknown" else "needs root"; "running" -> "running"; "offline" -> "off"; else -> npuState },
                if (fastrpc) "${Tools.RPC_NODE} present" else "${Tools.RPC_NODE} missing",
                when (npuState) { "running" -> Mark.GOOD; null -> Mark.NONE; else -> Mark.WARN }),
            SpecFact(FactKind.ROOT, "Root", when { via == RootVia.AYN -> "AYN root"; magisk != null -> "Magisk $magisk"; rooted -> "su"; else -> "no root" },
                listOfNotNull(selinux?.let { "SELinux $it" }, vbmeta?.let { "bootloader $it" }).joinToString(" · ").ifBlank { null },
                if (rooted) Mark.GOOD else Mark.NONE),
        )

        fun pills(): List<String> = listOfNotNull(
            socModel,
            if (coreCount != null && topGhz != null) "$coreCount-core $topGhz" else null,
            gpuName,
            ramGb?.let { "$it GB RAM" },
            storageGb?.let { listOfNotNull(sizeText(it), ufs).joinToString(" ") },
            api.rates.firstOrNull()?.let { "${fmt(it)} Hz" + if (hdrNames.isNotEmpty()) " HDR" else "" },
            (designMah ?: estMah)?.let { "${n(it)} mAh" },
            "Android ${raw.prop("ro.build.version.release") ?: api.release}",
        )
    }

    private data class Zone(val type: String, val temp: Int?, val trips: List<Pair<String, Int>>)

    /** Thermal values are milli-degrees; small values are not temperatures. */
    private fun celsius(v: Int): Int? = if (abs(v) >= 1000) (v / 1000.0).roundToInt() else null

    private fun range(cpus: List<Int>): String =
        if (cpus.size > 1 && cpus.last() - cpus.first() == cpus.size - 1) "${cpus.first()}–${cpus.last()}" else cpus.joinToString(",")

    private fun ghz(khz: Long) = "${"%.2f".format(Locale.US, khz / 1e6)} GHz"
    private fun n(v: Int) = "%,d".format(Locale.US, v)
    private fun fmt(f: Float): String = if (f == f.roundToInt().toFloat()) f.roundToInt().toString() else "%.1f".format(Locale.US, f)

    private const val GIB = 1024.0 * 1024 * 1024
    private fun gibText(bytes: Long): String = "${fmt((bytes / GIB).toFloat().let { (it * 10).roundToInt() / 10f })} GB"
    private fun gbText(bytes: Long): String = "${(bytes / 1e9).roundToInt()} GB"
    private fun sizeText(gb: Long): String = if (gb >= 1000 && gb % 1024 == 0L) "${gb / 1024} TB" else "$gb GB"

    private val STEPS_RAM = listOf(1, 2, 3, 4, 6, 8, 10, 12, 16, 18, 20, 24, 32, 48, 64)
    private val STEPS_STORAGE = listOf(8L, 16L, 32L, 64L, 128L, 256L, 512L, 1024L, 2048L, 4096L)

    private fun brandName(s: String): String = s.trim().let {
        when {
            it.length <= 3 -> it.uppercase()
            it == it.uppercase() -> it.lowercase().replaceFirstChar { c -> c.uppercase() }
            else -> it.replaceFirstChar { c -> c.uppercase() }
        }
    }

    private fun usbSpeed(s: String?): String? = when (s?.trim()) {
        "super-speed-plus" -> "USB 3 Gen 2 (10 Gbps)"
        "super-speed" -> "USB 3 (5 Gbps)"
        "high-speed" -> "USB 2"
        null, "", "UNKNOWN" -> null
        else -> s
    }

    private fun panelText(s: String?): String? {
        val t = s?.trim()?.trimEnd(':')?.substringAfterLast(',')?.removePrefix("mdss_dsi_")?.ifBlank { null } ?: return null
        val name = t.substringBefore('_')
        val flags = listOfNotNull(
            "DSC".takeIf { t.contains("_dsc") },
            "command mode".takeIf { t.endsWith("_cmd") },
            "video mode".takeIf { t.endsWith("_video") || t.endsWith("_vid") },
        )
        return (listOf(name) + flags).joinToString(" · ")
    }

    private val HDR = mapOf(1 to "Dolby Vision", 2 to "HDR10", 3 to "HLG", 4 to "HDR10+")
    private val STATUS = mapOf(2 to "charging", 3 to "discharging", 4 to "not charging", 5 to "full")
    private val LEVELS = listOf("None", "Light", "Moderate", "Severe", "Critical", "Emergency", "Shutdown")
    private val THERMAL_STATUS = listOf("none", "light", "moderate", "severe", "critical", "emergency", "shutdown")

    /** Zones that measure current, voltage or charge, not temperature. */
    private val NOT_TEMP = Regex("(?i)(bcl|ibat|vbat|socd|-lvl|cdev|vdd|soc$)")

    private val PARTS = listOf(
        "CPU" to Regex("(?i)^(cpu|cpuss|apc|cpu_)"),
        "Graphics" to Regex("(?i)^(gpu|gpuss)"),
        "NPU" to Regex("(?i)^(nsp|npu|cdsp|q6-hvx)"),
        "Memory" to Regex("(?i)^ddr"),
        "Board" to Regex("(?i)(sys-therm|skin|xo-therm|board|quiet|shell|conn-therm)"),
        "Power chips" to Regex("(?i)^(pm|pmic|pmr|smb)"),
        "Battery" to Regex("(?i)^(battery|batt|bms)"),
        "Video / camera" to Regex("(?i)^(video|camera|cam)"),
        "Modem" to Regex("(?i)^(mdm|modem|qtm)"),
        "Always-on" to Regex("(?i)^aoss"),
    )

    private val SOCS = mapOf(
        "CQ8725S" to "Dragonwing Q8 (Snapdragon 8 Elite class)",
        "SM8850" to "Snapdragon 8 Elite Gen 5",
        "SM8750" to "Snapdragon 8 Elite",
        "SM8750P" to "Snapdragon 8 Elite",
        "SM8735" to "Snapdragon 8s Gen 4",
        "SM8650" to "Snapdragon 8 Gen 3",
        "SM8635" to "Snapdragon 8s Gen 3",
        "SM8550" to "Snapdragon 8 Gen 2",
        "SM8475" to "Snapdragon 8+ Gen 1",
        "SM8450" to "Snapdragon 8 Gen 1",
        "SM7675" to "Snapdragon 7+ Gen 3",
        "QCS8550" to "QCS8550 (Snapdragon 8 Gen 2 class)",
    )

    private val CORES = mapOf(
        "0x41:0xd03" to "Cortex-A53", "0x41:0xd05" to "Cortex-A55", "0x41:0xd08" to "Cortex-A72",
        "0x41:0xd0b" to "Cortex-A76", "0x41:0xd0d" to "Cortex-A77", "0x41:0xd41" to "Cortex-A78", "0x41:0xd44" to "Cortex-X1",
        "0x41:0xd46" to "Cortex-A510", "0x41:0xd47" to "Cortex-A710", "0x41:0xd48" to "Cortex-X2", "0x41:0xd4d" to "Cortex-A715",
        "0x41:0xd4e" to "Cortex-X3", "0x41:0xd80" to "Cortex-A520", "0x41:0xd81" to "Cortex-A720", "0x41:0xd82" to "Cortex-X4",
        "0x41:0xd85" to "Cortex-X925", "0x41:0xd87" to "Cortex-A725", "0x51:0x001" to "Oryon",
    )
}
