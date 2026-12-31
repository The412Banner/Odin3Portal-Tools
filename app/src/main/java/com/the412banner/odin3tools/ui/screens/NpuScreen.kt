package com.the412banner.odin3tools.ui.screens

import androidx.compose.animation.AnimatedContent
import com.the412banner.odin3tools.ui.components.FitRow
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.the412banner.odin3tools.core.ModuleState
import com.the412banner.odin3tools.core.NpuState
import com.the412banner.odin3tools.core.Tools
import com.the412banner.odin3tools.ui.AppViewModel
import com.the412banner.odin3tools.ui.NpuDetails
import com.the412banner.odin3tools.ui.Screen
import com.the412banner.odin3tools.ui.components.AppCard
import com.the412banner.odin3tools.ui.components.Banner
import com.the412banner.odin3tools.ui.components.BusyButton
import com.the412banner.odin3tools.ui.components.Console
import com.the412banner.odin3tools.ui.components.LeadIcon
import com.the412banner.odin3tools.ui.components.MonoText
import com.the412banner.odin3tools.ui.components.RiskDialog
import com.the412banner.odin3tools.ui.components.SectionTitle
import com.the412banner.odin3tools.ui.components.Tone
import com.the412banner.odin3tools.ui.components.TwoPane
import com.the412banner.odin3tools.ui.theme.LocalExtra

private enum class NpuAsk { ON, OFF, MODULE_ON, MODULE_OFF, SETTINGS_ON, SETTINGS_CHECK, DETAILS }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NpuScreen(vm: AppViewModel, wide: Boolean, go: (Screen) -> Unit) {
    val s by vm.status.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val details by vm.npuDetails.collectAsStateWithLifecycle()
    val acked by vm.diagnosticsAcked.collectAsStateWithLifecycle()
    val x = LocalExtra.current
    val scroll = rememberScrollState()
    var ask by remember { mutableStateOf<NpuAsk?>(null) }
    val running = s.npu == NpuState.RUNNING
    val locked = s.loaded && !s.npuSupported
    val starting = busy == "npu-on" || busy == "npu-settings"
    val stopping = busy == "npu-off"
    /** Turned off in the app: the module stays loaded, so only the app's Turn on (remoteproc start) can bring it back. */
    val offButLoaded = s.npuModLoaded && !running
    val idle = busy == null

    LaunchedEffect(busy) { if (!wide && busy?.let { it in setOf("npu-on", "npu-off", "module", "details", "npu-settings", "npu-check") } == true) scroll.animateScrollTo(scroll.maxValue) }

    TwoPane(wide, scroll, left = {
        // status hero
        Surface(Modifier.fillMaxWidth().padding(top = 4.dp), shape = RoundedCornerShape(22.dp), color = x.surf1, border = BorderStroke(1.dp, x.outlineV)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                NpuOrb(running = running, busy = starting || stopping, locked = locked)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    AnimatedContent(
                        when { locked -> "Locked"; starting -> "Starting…"; stopping -> "Stopping…"; running -> "Running"; s.npuBootPending -> "Starting at boot…"; s.npu == NpuState.UNKNOWN -> "Unknown"; else -> "Off" },
                        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(150)) }, label = "state",
                    ) { Text(it, fontSize = 22.sp, fontWeight = FontWeight.SemiBold) }
                    Text(
                        when {
                            locked -> "Chip or kernel is not the tested one. Nothing will be loaded."
                            s.npuBootPending -> "The Magisk module starts the NPU about 10 s after boot finished. This page updates by itself."
                            running -> "Stays on until you turn it off or restart."
                            s.npu == NpuState.UNKNOWN -> "Root is needed to read the NPU state."
                            else -> "Switched off by the bootloader. Turning it on changes no partition."
                        },
                        fontSize = 12.5.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (locked) Banner(Tone.ERR, Icons.Rounded.Warning, "Not supported on this firmware",
            "The module was built for chip ${Tools.SOC_OK} with kernel ${Tools.KERNEL_OK}. This device reports ${s.soc} / ${s.kernel}. Loading it on another kernel can crash the device, so the app refuses. Check for an app update.")

        AppCard {
            FitRow(
                control = {
                    if (running) BusyButton("Turn off", Icons.Rounded.PowerSettingsNew, { ask = NpuAsk.OFF },
                        busy = busy == "npu-off", enabled = idle && s.rooted && !locked, style = "tonal")
                    else BusyButton("Turn on", Icons.Rounded.PlayArrow, { ask = NpuAsk.ON },
                        busy = busy == "npu-on", enabled = idle && s.rooted && !locked)
                },
                lead = { LeadIcon(Icons.Rounded.Bolt, if (running) Tone.OK else Tone.PRIMARY) },
            ) {
                Text(if (running) "Turn off now" else "Turn on now", fontWeight = FontWeight.Medium)
                Text(
                    if (running) "Stops the NPU until you turn it on again or restart. The module stays loaded, idle."
                    else if (offButLoaded) "The module is still loaded: starts the NPU again without loading it a second time."
                    else "Loads ${Tools.KO_NAME} (checksum checked) and starts the NPU until the next restart.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (s.rooted && !locked) Text(
                "Quick Settings tile: edit your Quick Settings and add the NPU tile to switch the NPU on and off without opening the app. It works after you turned the NPU on or off here once.",
                Modifier.padding(top = 10.dp), fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            FitRow(
                control = {
                    Switch(
                        checked = s.module == ModuleState.ON,
                        onCheckedChange = { ask = if (it) NpuAsk.MODULE_ON else NpuAsk.MODULE_OFF },
                        enabled = idle && s.rooted && (s.module != ModuleState.NONE || !locked),
                    )
                },
                controlWidth = 60.dp,
                lead = { LeadIcon(Icons.Rounded.RestartAlt) },
            ) {
                    Text("Start at every boot", fontWeight = FontWeight.Medium)
                    Text(
                        when (s.module) {
                            ModuleState.ON -> "Magisk module ${Tools.MODULE_ID} is installed and on."
                            ModuleState.DISABLED -> "The module switched itself off (a start did not finish, or it was turned off in Magisk)."
                            ModuleState.REMOVING -> "The module is removed at the next restart."
                            ModuleState.NONE -> "Installs Magisk module ${Tools.MODULE_ID}. Crash guard: if a start never finishes, it switches itself off."
                            ModuleState.UNKNOWN -> "Needs root (Magisk)."
                        },
                        fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }
            s.moduleLog?.let { log ->
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LeadIcon(Icons.Rounded.Description)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Last boot start", fontWeight = FontWeight.Medium)
                        MonoText(log)
                    }
                }
            }
            if (!s.rooted && s.loaded) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text("Needs root. Without root, use the Settings script below.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SectionTitle("NPU details" + if (details != null) " · read from the running NPU" else "")
        DetailsGrid(details, wide)
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BusyButton("Read details", Icons.Rounded.Refresh, { if (acked) vm.readDetails() else ask = NpuAsk.DETAILS },
                busy = busy == "details", enabled = idle && s.rooted && running, style = "tonal")
            BusyButton("Open tests", Icons.Rounded.Science, { go(Screen.TESTS) }, style = "outline")
        }

        SectionTitle("Without root")
        AppCard {
            Text("AYN's Run script as Root can turn the NPU on until the next restart. The app puts the files in Download and opens Settings; you pick the script there.",
                fontSize = 12.5.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!s.fileAccess && !s.rooted) FlowRow(Modifier.padding(top = 10.dp)) {
                BusyButton("Allow file access", Icons.Rounded.FolderOpen, { vm.requestFileAccess() }, style = "tonal")
            }
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BusyButton("Turn on via Settings", Icons.Rounded.OpenInNew, { ask = NpuAsk.SETTINGS_ON },
                    busy = busy == "npu-settings", enabled = idle && !locked && !offButLoaded && (s.fileAccess || s.rooted), style = "tonal")
                BusyButton("Check via Settings", Icons.Rounded.Search, { ask = NpuAsk.SETTINGS_CHECK },
                    busy = busy == "npu-check", enabled = idle && (s.fileAccess || s.rooted), style = "outline")
            }
            if (offButLoaded) Text(
                "The NPU was turned off in the app, so its module is still loaded. The Settings script only loads the module and refuses here: use Turn on above or the Quick Settings tile.",
                Modifier.padding(top = 8.dp), fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MonoText("Download/run-npu-on.sh · run-npu-check.sh · ${Tools.DL_DIR}/", Modifier.padding(top = 8.dp))
        }
    }, right = { fill ->
        Console(
            vm.npuConsole, "NPU output", modifier = if (fill) Modifier.weight(1f) else Modifier, height = if (fill) null else 280.dp,
            onSave = { vm.save("npu-log.txt", vm.npuConsole.text()) }, onShare = { vm.share("npu-log.txt", vm.npuConsole.text()) },
        )
    })

    val close = { ask = null }
    when (ask) {
        NpuAsk.ON, NpuAsk.SETTINGS_ON -> RiskDialog(
            title = "Turn on the NPU?",
            body = listOf(
                "The tool checks the chip (${Tools.SOC_OK}), the kernel (${Tools.KERNEL_OK}) and the module checksum, then loads the kernel module ${Tools.KO_NAME} as root.",
                "The NPU stays on until you turn it off (here or with the Quick Settings tile) or restart. The module cannot be unloaded; turning off stops the NPU and leaves the module idle.",
                if (ask == NpuAsk.SETTINGS_ON) "The app copies run-npu-on.sh and ${Tools.DL_DIR}/ to Download and opens Settings, where you pick run-npu-on.sh in Run script as Root."
                else "The app runs it as root (Magisk, or AYN root)."
            ),
            confirm = "Turn on",
            extraChecks = listOf("I understand a kernel module is loaded into the running system."),
            // Read ask now, not in the lambda: RiskDialog calls onDismiss (ask = null) before onConfirm.
            onConfirm = if (ask == NpuAsk.ON) vm::npuOn else vm::npuViaSettings, onDismiss = close,
        )
        NpuAsk.OFF -> RiskDialog(
            title = "Turn off the NPU?",
            body = listOf(
                "Stops cdsprpcd and the NPU processor (CDSP) as root. Apps using the NPU right now (llama.cpp, QNN) lose it.",
                "${Tools.KO_NAME} cannot be unloaded: it stays loaded but idle. Turn on starts the NPU again without loading it a second time; a restart is the full reset.",
                "Turning the NPU off and on without a restart was tested on the Retroid Pocket Nova, not yet on this device. If it does not stop, restart the device.",
            ),
            confirm = "Turn off",
            onConfirm = { vm.npuOff() }, onDismiss = close,
        )
        NpuAsk.MODULE_ON -> RiskDialog(
            title = "Start the NPU at every boot?",
            body = listOf(
                "Installs the Magisk module ${Tools.MODULE_ID}. About 10 s after each boot it loads ${Tools.KO_NAME}, only on chip ${Tools.SOC_OK} with kernel ${Tools.KERNEL_OK}.",
                "Crash guard: if a start never finishes (the device crashed while loading), the module switches itself off at the next boot instead of trying again.",
            ),
            confirm = "Install",
            extraChecks = listOf("I know how to switch off a module in the Magisk app if the device misbehaves."),
            onConfirm = { vm.setModule(true) }, onDismiss = close,
        )
        NpuAsk.MODULE_OFF -> RiskDialog(
            title = "Stop starting the NPU at boot?",
            body = listOf("Marks the Magisk module ${Tools.MODULE_ID} for removal. It is gone after the next restart. The NPU stays on until then if it is running."),
            confirm = "Remove", onConfirm = { vm.setModule(false) }, onDismiss = close,
        )
        NpuAsk.SETTINGS_CHECK -> RiskDialog(
            title = "Run the NPU check?",
            body = listOf("Runs run-npu-check.sh as root through AYN's Run script as Root. It only reads (NPU state, files, kernel log) and writes Download/${Tools.DL_DIR}-check.txt."),
            confirm = "Continue", onConfirm = { vm.npuCheckViaSettings() }, onDismiss = close,
        )
        NpuAsk.DETAILS -> RiskDialog(
            title = "Read NPU details?",
            body = listOf("Runs the test tool npu_check as root. It asks the running NPU for its capabilities and opens a stock code module. It changes nothing."),
            confirm = "Read", onConfirm = { vm.ackDiagnostics(); vm.readDetails() }, onDismiss = close,
        )
        null -> Unit
    }
}

@Composable
private fun NpuOrb(running: Boolean, busy: Boolean, locked: Boolean) {
    val x = LocalExtra.current
    val cs = MaterialTheme.colorScheme
    val t = rememberInfiniteTransition(label = "orb")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "pulse")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "spin")
    val core by animateColorAsState(
        when { locked -> x.errC; running -> cs.primary; else -> x.surf3 }, tween(500), label = "core",
    )
    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
        if (running) {
            listOf(0f, 0.5f).forEach { off ->
                val p = (pulse + off) % 1f
                Box(Modifier.size(64.dp).scale(1f + p * 0.6f).alpha(0.7f * (1f - p)).clip(CircleShape).background(cs.primary.copy(alpha = 0.35f)))
            }
        }
        if (busy) Canvas(Modifier.size(74.dp)) {
            drawArc(cs.primary, startAngle = spin, sweepAngle = 100f, useCenter = false, style = Stroke(width = 5f))
        }
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(
                if (running) Brush.radialGradient(listOf(Color(0xFF9FF2E7), core, Color(0xFF0D6B62))) else Brush.linearGradient(listOf(core, core))
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (locked) Icons.Rounded.Lock else Icons.Rounded.Memory, null, Modifier.size(30.dp),
                tint = when { locked -> x.err; running -> Color(0xFF00221F); else -> cs.onSurfaceVariant })
        }
    }
}

@Composable
private fun DetailsGrid(d: NpuDetails?, wide: Boolean) {
    val x = LocalExtra.current
    val items: List<Triple<String, String, String>> = if (d == null) List(6) { Triple(listOf("Hexagon", "HVX units", "VTCM", "Unsigned processes", "HMX report", "Signed open")[it], "", "") } else {
        val arch = d.values["ARCH_VER"]
        val hvx = d.values["HVX_SUPPORT_128B"]
        val vtcm = d.values["VTCM_PAGE"]
        val vtcmN = d.values["VTCM_COUNT"]
        listOf(
            Triple("Hexagon", arch?.let { "V" + (it and 0xFF).toString(16) } ?: "—", arch?.let { "0x" + it.toString(16) } ?: ""),
            Triple("HVX units", hvx?.toString() ?: "—", "× 128-byte"),
            Triple("VTCM", vtcm?.let { "${it / 1024 / 1024} MiB" } ?: "—", vtcmN?.let { "× $it" } ?: ""),
            Triple("Unsigned processes", if (d.values["UNSIGNED_PD_SUPPORT"] == 1L) "Yes" else "No", if (d.unsignedEnable == 0) "enable ok" else ""),
            Triple("HMX report", "${d.values["HMX_SUPPORT_DEPTH"] ?: "—"} / ${d.values["HMX_SUPPORT_SPATIAL"] ?: "—"}", "depth / spatial"),
            Triple("Signed open", if (d.signedOpen == 0) "OK" else d.signedOpen?.toString() ?: "—", "stock module"),
        )
    }
    val cols = if (wide) 3 else 2
    val t = rememberInfiniteTransition(label = "shimmer")
    val a by t.animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    items.chunked(cols).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (k, v, sub) ->
                Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = x.surf2) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(k, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (d == null) Box(Modifier.padding(top = 5.dp).fillMaxWidth(0.6f).height(16.dp).clip(RoundedCornerShape(6.dp)).alpha(a).background(x.surf3))
                        else Row(verticalAlignment = Alignment.Bottom) {
                            Text(v, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            if (sub.isNotEmpty()) { Spacer(Modifier.width(5.dp)); Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
