package com.the412banner.odin3tools.ui.screens

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.SystemUpdate
import com.the412banner.odin3tools.core.Updater
import androidx.compose.ui.text.style.TextOverflow
import com.the412banner.odin3tools.ui.components.gridColumns
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.the412banner.odin3tools.core.ModuleState
import com.the412banner.odin3tools.core.NpuState
import com.the412banner.odin3tools.core.RootVia
import com.the412banner.odin3tools.core.Tools
import com.the412banner.odin3tools.ui.AppViewModel
import com.the412banner.odin3tools.ui.Screen
import com.the412banner.odin3tools.ui.components.AppCard
import com.the412banner.odin3tools.ui.components.Banner
import com.the412banner.odin3tools.ui.components.LeadIcon
import com.the412banner.odin3tools.ui.components.ScreenColumn
import com.the412banner.odin3tools.ui.components.SectionTitle
import com.the412banner.odin3tools.ui.components.StatusTile
import com.the412banner.odin3tools.ui.components.Tone
import com.the412banner.odin3tools.ui.components.ToneChip
import com.the412banner.odin3tools.ui.theme.LocalExtra

private data class TileData(val icon: ImageVector, val label: String, val value: String, val detail: String?, val tone: Tone?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(vm: AppViewModel, wide: Boolean, go: (Screen) -> Unit) {
    val s by vm.status.collectAsStateWithLifecycle()
    val x = LocalExtra.current
    ScreenColumn {
        // device hero
        Surface(
            Modifier.fillMaxWidth().padding(top = 4.dp), shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, x.outlineV), color = x.surf2,
        ) {
            Box(Modifier.background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, x.surf2)))) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LeadIcon(Icons.Rounded.VideogameAsset, Tone.PRIMARY, 48)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.deviceName, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                            Text("${s.soc.ifBlank { "?" }} · kernel ${s.kernel.substringBefore('-')}", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ToneChip(s.firmware, Tone.NEUTRAL, wrap = true)
                        if (s.firmwareTested) ToneChip("Tested firmware", Tone.OK, Icons.Rounded.Check)
                        else ToneChip("Untested firmware", Tone.WARN, Icons.Rounded.Warning)
                    }
                }
            }
        }

        val upd by vm.update.collectAsStateWithLifecycle()
        (upd as? Updater.Check.Newer)?.let { u ->
            Banner(Tone.PRIMARY, Icons.Rounded.SystemUpdate, "Update available", "O3P Tools ${u.release.version} is ready.") {
                Button({ vm.updatePrompt.value = u.release }) { Text("Update") }
            }
        }
        if (s.loaded && !s.isKnownDevice) Banner(Tone.WARN, Icons.Rounded.Warning, "Not an Odin",
            "These tools were made for the AYN Odin 3 Portal, Odin 3 and Odin 2 Portal. On ${s.model} the NPU tool stays locked unless the chip and kernel match.")
        if (s.loaded && s.firmwareChanged) Banner(Tone.WARN, Icons.Rounded.SystemUpdate, "Firmware changed",
            "Your boot backup is from older firmware. Open the root kit and tap Start over before rooting again.") {
            FilledTonalButton({ go(Screen.ROOT) }) { Text("Root kit") }
        }
        if (s.loaded && s.isOdin2Portal) Banner(Tone.INFO, Icons.Rounded.Info, "NPU tool: Odin 3 only",
            "The root kit, firmware update help, monitor, spec sheet and backups work on the Odin 2 Portal. The NPU tool is made for the Odin 3 chip and stays locked here.")
        else if (s.loaded && !s.kernelOk) Banner(Tone.ERR, Icons.Rounded.Warning, "Kernel not supported",
            "Kernel ${s.kernel} is not the tested ${Tools.KERNEL_OK}. The NPU tool is locked and the start-at-boot module skips loading.")
        if (s.loaded && !s.rooted) {
            when {
                s.magiskNoPrompt && s.magiskApp != null -> Banner(Tone.INFO, Icons.Rounded.Shield, "Allow O3P Tools in Magisk",
                    "Magisk ${s.magiskApp} has no root pop-up. In Magisk tap + and pick O3P Tools. Or let root kit step 6 do it through Settings.") {
                    Button({ vm.openMagiskSuperuser() }) { Text("Open Magisk") }
                    FilledTonalButton({ vm.rootFocus.value = 6; go(Screen.ROOT) }) { Text("Step 6") }
                }
                s.magiskNoPrompt -> Banner(Tone.INFO, Icons.Rounded.Shield, "Allow O3P Tools in Magisk",
                    "Magisk runs without its app. Root kit step 6 allows O3P Tools through Settings.") {
                    FilledTonalButton({ vm.rootFocus.value = 6; go(Screen.ROOT) }) { Text("Step 6") }
                }
                s.magiskActive -> Banner(Tone.INFO, Icons.Rounded.Shield, "Magisk is running",
                    "Tap Check root, then allow O3P Tools on the Magisk pop-up.") {
                    FilledTonalButton({ vm.grantRoot() }) { Text("Check root") }
                }
                s.magiskApp != null -> Banner(Tone.INFO, Icons.Rounded.Shield, "Magisk app found",
                    "Magisk is not running yet. Continue with the root kit.") {
                    FilledTonalButton({ go(Screen.ROOT) }) { Text("Root kit") }
                }
                else -> Banner(Tone.INFO, Icons.Rounded.Info, "Not rooted",
                    "The root kit works without a PC: it uses AYN's Run script as Root. Start with step 1.") {
                    FilledTonalButton({ go(Screen.ROOT) }) { Text("Open root kit") }
                }
            }
        }

        SectionTitle("Status")
        val tiles = listOf(
            TileData(Icons.Rounded.Shield, "Root", if (s.rootVia == RootVia.AYN) "AYN root" else if (s.rooted) "Magisk ${s.magiskVersion ?: ""}" else "Not rooted",
                if (s.rootVia == RootVia.AYN) "built-in service, no Magisk needed" else if (s.rooted) "su granted to this app" else if (s.magiskNoPrompt) "allow O3P Tools in Magisk" else if (s.magiskActive) "tap Check root" else if (s.magiskApp != null) "Magisk app ${s.magiskApp}" else "root kit available",
                if (s.rooted) Tone.OK else Tone.WARN),
            TileData(Icons.Rounded.Memory, "NPU", when (s.npu) { NpuState.RUNNING -> "Running"; NpuState.OFF -> "Off"; NpuState.ABSENT -> "Not found"; NpuState.UNKNOWN -> "Unknown" },
                if (s.npu == NpuState.UNKNOWN && !s.rooted) "needs root to read" else Tools.CDSP_NAME.substringAfter('.'),
                when (s.npu) { NpuState.RUNNING -> Tone.OK; NpuState.ABSENT -> Tone.ERR; else -> null }),
            TileData(Icons.Rounded.Bolt, "NPU at boot", when (s.module) { ModuleState.ON -> "On"; ModuleState.DISABLED -> "Switched off"; ModuleState.REMOVING -> "Removed at restart"; ModuleState.NONE -> "Off"; ModuleState.UNKNOWN -> "—" },
                "Magisk module ${Tools.MODULE_ID}", when (s.module) { ModuleState.ON -> Tone.OK; ModuleState.DISABLED -> Tone.WARN; else -> null }),
            TileData(Icons.Rounded.SdStorage, "Boot backup", if (!s.kit.readable) "—" else if (s.kit.backup) "Saved" else "Not made",
                if (!s.kit.readable) "allow file access to check" else "Download/RetroidRoot/boot-backup",
                if (!s.kit.readable) null else if (s.kit.backup) Tone.OK else Tone.WARN),
            TileData(Icons.Rounded.ViewStream, "Boot slot", s.slot.ifBlank { "—" }, "only this slot is written", null),
            TileData(Icons.Rounded.Key, "Boot state", s.verifiedBoot.ifBlank { "—" }, if (s.verifiedBoot == "orange") "bootloader unlocked" else null, null),
            if (s.isOdin2Portal) TileData(Icons.Rounded.Layers, "Kernel", s.kernel.substringBefore('-'), "NPU tool: Odin 3 only", null)
            else TileData(Icons.Rounded.Layers, "Kernel", if (s.kernelOk) "Supported" else "Not supported", s.kernel, if (s.kernelOk) Tone.OK else Tone.ERR),
            TileData(Icons.Rounded.Security, "SELinux", s.selinux.ifBlank { "—" }, if (s.selinux.isBlank()) "needs root to read" else null, null),
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = gridColumns(maxWidth, 175.dp, 4)
        Column {
        tiles.chunked(cols).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { c, t ->
                    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
                    androidx.compose.animation.AnimatedVisibility(
                        appear, Modifier.weight(1f),
                        enter = fadeIn(tween(350, delayMillis = (r * cols + c) * 40)) + slideInVertically(tween(420, delayMillis = (r * cols + c) * 40)) { it / 4 },
                    ) { StatusTile(t.icon, t.label, t.value, t.detail, t.tone) }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        }
        }

        SectionTitle("Quick actions")
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val actions = listOf<Triple<ImageVector, String, Screen>>(
                Triple(Icons.Rounded.Science, "Run tests", Screen.TESTS),
                Triple(Icons.Rounded.Description, "Spec sheet", Screen.SPEC),
                Triple(Icons.Rounded.Save, "Boot backup", Screen.BACKUP),
                Triple(Icons.Rounded.FolderOpen, "Root kit", Screen.ROOT),
            )
            val per = gridColumns(maxWidth, 104.dp, 4)
            Column {
                actions.chunked(per).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (icon, label, target) -> QuickAction(icon, label, Modifier.weight(1f)) { go(target) } }
                        repeat(per - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        AppCard(tonal = true) {
            Row {
                Icon(Icons.Rounded.Warning, null, Modifier.size(20.dp), tint = x.warn)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Use at your own risk. These tools change how the device starts and runs. Rooting can void your AYN warranty. Not made, supported or endorsed by AYN.",
                    fontSize = 12.5.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun QuickAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val x = LocalExtra.current
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(16.dp), color = x.surf2) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(6.dp))
            Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
