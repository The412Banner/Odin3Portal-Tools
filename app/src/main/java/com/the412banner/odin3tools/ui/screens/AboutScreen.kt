package com.the412banner.odin3tools.ui.screens

import androidx.compose.foundation.BorderStroke
import com.the412banner.odin3tools.ui.TEXT_SIZES
import androidx.compose.material.icons.rounded.FormatSize
import com.the412banner.odin3tools.ui.components.FitRow
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.the412banner.odin3tools.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.the412banner.odin3tools.BuildConfig
import com.the412banner.odin3tools.core.Magisk
import com.the412banner.odin3tools.core.Tools
import com.the412banner.odin3tools.core.Updater
import com.the412banner.odin3tools.ui.AppViewModel
import com.the412banner.odin3tools.ui.components.AppCard
import com.the412banner.odin3tools.ui.components.BusyButton
import com.the412banner.odin3tools.ui.components.LeadIcon
import com.the412banner.odin3tools.ui.components.MonoText
import com.the412banner.odin3tools.ui.components.ScreenColumn
import com.the412banner.odin3tools.ui.components.SectionTitle
import com.the412banner.odin3tools.ui.components.Segmented
import com.the412banner.odin3tools.ui.components.Tone
import com.the412banner.odin3tools.ui.theme.LocalExtra

@Composable
fun AboutScreen(vm: AppViewModel, wide: Boolean) {
    val theme by vm.theme.collectAsStateWithLifecycle()
    val textSize by vm.textSize.collectAsStateWithLifecycle()
    val check by vm.checkUpdates.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    val progress by vm.updateProgress.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val x = LocalExtra.current
    ScreenColumn {
        Surface(Modifier.fillMaxWidth().padding(top = 4.dp), shape = RoundedCornerShape(22.dp), color = x.surf2, border = BorderStroke(1.dp, x.outlineV)) {
            Box(Modifier.background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, x.surf2)))) {
                Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(R.drawable.app_logo), "O3P Tools", Modifier.size(104.dp).clip(RoundedCornerShape(24.dp)))
                    Spacer(Modifier.size(10.dp))
                    Text("O3P Tools", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    Text("App ${BuildConfig.VERSION_NAME} · rootkit ${BuildConfig.ROOTKIT_VERSION} · npu ${BuildConfig.NPU_VERSION}",
                        fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }

        AppCard {
            FitRow(
                control = {
                    if (update is Updater.Check.Newer) BusyButton("Install", Icons.Rounded.SystemUpdate, { vm.installUpdate() }, busy = busy == "update", enabled = busy == null)
                    else BusyButton("Check", Icons.Rounded.Refresh, { vm.checkUpdate(manual = true) }, style = "tonal")
                },
                lead = { LeadIcon(Icons.Rounded.SystemUpdate, Tone.PRIMARY) },
            ) {
                    Text("Updates", fontWeight = FontWeight.Medium)
                    Text(
                        when (val u = update) {
                            null -> "Checks the GitHub releases of ${Tools.REPO}"
                            is Updater.Check.Newer -> "Version ${u.release.version} is available"
                            is Updater.Check.UpToDate -> if (u.latest == null) "No app release yet" else "Up to date (latest ${u.latest})"
                            Updater.Check.Failed -> "Could not reach GitHub"
                        },
                        fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }
            progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(4.dp))) }
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = x.outlineV)
            FitRow(control = { Switch(check, vm::setCheckUpdates) }, controlWidth = 60.dp) {
                Text("Check at start", fontWeight = FontWeight.Medium)
                Text("Only tells you; never installs by itself", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        AppCard {
            FitRow(
                control = { Segmented(listOf("system" to "System", "dark" to "Dark", "light" to "Light"), theme, vm::setTheme) },
                controlWidth = 190.dp,
                lead = { LeadIcon(Icons.Rounded.Palette) },
            ) { Text("Theme", fontWeight = FontWeight.Medium) }
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = x.outlineV)
            FitRow(
                control = { Segmented(TEXT_SIZES.map { (k, v) -> k to v.first }, textSize, vm::setTextSize) },
                controlWidth = 270.dp,
                lead = { LeadIcon(Icons.Rounded.FormatSize) },
            ) {
                Text("Text size", fontWeight = FontWeight.Medium)
                Text("The app keeps one layout on every display size; this changes only its text", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SectionTitle("Bundled tools")
        AppCard {
            listOf(
                "Root kit" to "rootkit ${BuildConfig.ROOTKIT_VERSION} · run-1 … run-6",
                "NPU module" to "${Tools.KO_NAME} ${Tools.KO_SHA256.take(8)}…${Tools.KO_SHA256.takeLast(4)} (${Tools.npu.device})",
                "Magisk module" to (if (Tools.npu.supportsBoot) "${Tools.MODULE_ID} · ${Tools.MODULE_ZIP}" else "Temporary NPU activation only"),
                "Test tools" to "npu_ping · npu_check · npu_check_unsigned",
                "Magisk app" to "downloaded from GitHub (topjohnwu), tested with ${Magisk.TESTED}",
                "Tested on" to "${Tools.FIRMWARE_TESTED} · ${Tools.FIRMWARE_TESTED_ODIN3} (by a user) · ${Tools.KERNEL_OK} · Odin 2 Portal: NPU on V1.0.0.338 (${Tools.ODIN2P_NPU.kernels.first()}) and EV1.0.0.473 (temporary), root kit on ${Tools.FIRMWARE_TESTED_ODIN2P.joinToString(" + ")}",
            ).forEach { (k, v) ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text(k, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
                    MonoText(v, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }

        SectionTitle("Credits")
        AppCard {
            Credit(Icons.Rounded.Favorite, "yantalibal-null", "Found that the Odin 3 NPU is only switched off by software; wrote the kernel module (Nexagon-sm8750)") { vm.openUrl("https://github.com/yantalibal-null/Nexagon-sm8750") }
            HorizontalDivider(color = x.outlineV)
            Credit(Icons.Rounded.Favorite, "topjohnwu", "Magisk") { vm.openUrl(Magisk.RELEASES_PAGE) }
            HorizontalDivider(color = x.outlineV)
            Credit(Icons.Rounded.Favorite, "Armada OS", "Enables the same CDSP under Linux; confirmed the hardware works") { vm.openUrl("https://github.com/armada-os/armada") }
            HorizontalDivider(color = x.outlineV)
            Credit(Icons.Rounded.Code, "Source code", "github.com/${Tools.REPO} · GPL-2.0") { vm.openUrl("https://github.com/${Tools.REPO}") }
        }

        AppCard(tonal = true) {
            Row {
                Icon(Icons.Rounded.Warning, null, Modifier.size(20.dp), tint = x.warn)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Disclaimer. Use these tools at your own risk. They change how your device starts and runs; a mistake can stop it from booting or cause data loss. The authors are not liable for any damage, data loss or other problems. Rooting and changing system behaviour can void your AYN warranty. Not made, supported or endorsed by AYN and not affiliated with AYN in any way.",
                    fontSize = 12.5.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Credit(icon: ImageVector, name: String, what: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LeadIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.Medium)
            Text(what, fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
