package com.the412banner.odin3tools.ui.screens

import androidx.compose.animation.animateColorAsState
import kotlinx.coroutines.delay
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.the412banner.odin3tools.core.DeviceStatus
import com.the412banner.odin3tools.core.Magisk
import com.the412banner.odin3tools.core.RootVia
import com.the412banner.odin3tools.core.shortFirmware
import com.the412banner.odin3tools.ui.AppViewModel
import com.the412banner.odin3tools.ui.RESTORE_STEP
import com.the412banner.odin3tools.ui.ROOT_STEPS
import com.the412banner.odin3tools.ui.RootStep
import com.the412banner.odin3tools.ui.StepState
import com.the412banner.odin3tools.ui.components.AppCard
import com.the412banner.odin3tools.ui.components.Banner
import com.the412banner.odin3tools.ui.components.BusyButton
import com.the412banner.odin3tools.ui.components.Collapsible
import com.the412banner.odin3tools.ui.components.Console
import com.the412banner.odin3tools.ui.components.LeadIcon
import com.the412banner.odin3tools.ui.components.MonoText
import com.the412banner.odin3tools.ui.components.RiskDialog
import com.the412banner.odin3tools.ui.components.SectionTitle
import com.the412banner.odin3tools.ui.components.Tone
import com.the412banner.odin3tools.ui.components.ToneChip
import com.the412banner.odin3tools.ui.components.TwoPane
import com.the412banner.odin3tools.ui.theme.LocalExtra

private fun via(s: DeviceStatus) = when (s.rootVia) { RootVia.MAGISK -> "su"; RootVia.AYN -> "AYN root"; RootVia.NONE -> "Settings" }

/** Which warning to show before a root kit action. */
private sealed class Confirm {
    data class Step(val step: RootStep) : Confirm()
    data object Restart : Confirm()
    data object StartOver : Confirm()
}

@Composable
fun RootScreen(vm: AppViewModel, wide: Boolean) {
    val s by vm.status.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val x = LocalExtra.current
    val scroll = rememberScrollState()
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    val states = remember(s) { vm.stepStates(s) }
    val focus by vm.rootFocus.collectAsStateWithLifecycle()

    LaunchedEffect(busy) {
        if (!wide && busy?.startsWith("step") == true) scroll.animateScrollTo(scroll.maxValue)
    }
    LaunchedEffect(Unit) { vm.loadMagiskRelease() }

    TwoPane(wide, scroll, left = {
        if (s.firmwareChanged) Banner(Tone.WARN, Icons.Rounded.SystemUpdate, "Firmware changed",
            "Your boot backup is from ${shortFirmware(s.kit.backupFirmware)}, this device runs ${shortFirmware(s.firmware)}. " +
                "Start over moves the old files aside (nothing is deleted), then do the steps again.") {
            androidx.compose.material3.FilledTonalButton({ confirm = Confirm.StartOver }, enabled = busy == null) { Text("Start over") }
        }
        if (s.rooted && s.magiskActive) {
            Banner(Tone.OK, Icons.Rounded.CheckCircle, "Rooted with Magisk ${s.magiskVersion ?: ""}",
                "All steps are done. You can still run the checks again, or put stock init_boot back under Undo." +
                    if (s.rootVia == RootVia.AYN) " O3P Tools uses AYN's built-in root, so allowing it in Magisk is optional." else "")
        } else {
            if (s.rootVia == RootVia.AYN) Banner(Tone.OK, Icons.Rounded.CheckCircle, "Root through AYN's built-in service",
                "The steps run straight from the app, no Settings needed. Magisk is still needed for things like NPU at boot.")
            if (!s.fileAccess && !s.rooted) Banner(Tone.WARN, Icons.Rounded.FolderOpen, "Allow file access",
                "Without root the app puts the scripts in Download and reads their results there. Android asks for \"All files access\" once.") {
                androidx.compose.material3.FilledTonalButton({ vm.requestFileAccess() }) { Text("Allow") }
            }
            ProgressCard(states.count { it.value == StepState.DONE })
        }

        SectionTitle("Steps")
        Column(Modifier.padding(top = 8.dp)) {
            ROOT_STEPS.forEach { step ->
                val req = remember { BringIntoViewRequester() }
                LaunchedEffect(focus) {
                    if (focus == step.n) { delay(450); req.bringIntoView(); vm.rootFocus.value = null }
                }
                Box(Modifier.bringIntoViewRequester(req)) {
                    StepItem(step, states[step.n] ?: StepState.TODO, last = step.n == ROOT_STEPS.size) {
                        StepActions(vm, s, step, states[step.n] ?: StepState.TODO, busy) { confirm = Confirm.Step(it) }
                    }
                }
            }
        }

        if (s.kit.backup || s.magiskActive) {
            SectionTitle("Firmware update")
            UpdateCard(vm, s, busy, onPrepare = { confirm = Confirm.Step(RESTORE_STEP) }, onStartOver = { confirm = Confirm.StartOver })
        }

        SectionTitle("Undo")
        AppCard(border = x.err.copy(alpha = 0.4f)) {
            Row {
                LeadIcon(Icons.Rounded.RestartAlt, Tone.ERR)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(RESTORE_STEP.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(RESTORE_STEP.desc, fontSize = 12.5.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MonoText("${via(s)} → ${RESTORE_STEP.launcher} · result: Download/${RESTORE_STEP.result}", Modifier.padding(top = 6.dp))
                    s.kit.restoreResult?.let { MonoText(it, Modifier.padding(top = 4.dp), color = if (it.startsWith("RESULT: OK")) x.ok else x.err) }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BusyButton("Restore stock", Icons.Rounded.RestartAlt, { confirm = Confirm.Step(RESTORE_STEP) },
                            busy = busy == "step0", enabled = busy == null && (s.kit.backup || s.rooted) && !s.firmwareChanged, style = "outline", danger = true)
                        if (s.rooted) BusyButton("Restart", Icons.Rounded.PowerSettingsNew, { confirm = Confirm.Restart },
                            busy = busy == "restart", enabled = busy == null, style = "text")
                    }
                    if (s.firmwareChanged) Text("The backup is from other firmware and must not be written to this one.", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    if (!s.kit.backup && !s.rooted) Text("Needs a boot backup (step 2).", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }, right = { fill ->
        Console(
            vm.rootConsole, "Root kit · live result", modifier = if (fill) Modifier.weight(1f) else Modifier, height = if (fill) null else 280.dp,
            onSave = { vm.save("rootkit-log.txt", vm.rootConsole.text()) }, onShare = { vm.share("rootkit-log.txt", vm.rootConsole.text()) },
        )
        Text("Results are also kept in Download/RetroidRoot/ for sharing when you ask for help.", fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
    })

    when (val c = confirm) {
        is Confirm.Step -> StepRiskDialog(c.step, s, onConfirm = { vm.runRootStep(c.step) }, onDismiss = { confirm = null })
        Confirm.StartOver -> RiskDialog(
            title = "Start over on this firmware?",
            body = listOf(
                "Moves the old boot backup, the old Magisk-patched images and the old step results to a new folder in Download/RetroidRoot. Nothing is deleted.",
                "Then run steps 1 to 6 again. Step 2 saves this firmware's boot partitions.",
            ),
            confirm = "Start over", onConfirm = { vm.startOver() }, onDismiss = { confirm = null },
        )
        Confirm.Restart -> RiskDialog(
            title = "Restart now?", body = listOf("The device restarts right away. Save anything open first."),
            confirm = "Restart", onConfirm = { vm.restart() }, onDismiss = { confirm = null },
        )
        null -> Unit
    }
}

@Composable
private fun StepRiskDialog(step: RootStep, s: DeviceStatus, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val how = if (s.rooted) "The app runs ${step.base}.sh as root through ${s.rootVia.label}." else
        "The app copies ${step.launcher} to Download and opens Settings, where you pick it in Run script as Root. It then runs as root."
    val slot = s.slotLetter
    when (step.n) {
        4 -> RiskDialog(
            title = "Flash init_boot_$slot?",
            body = listOf(
                "This writes the Magisk-patched image to init_boot_$slot, the active slot. The other slot is not touched.",
                "If the read-back does not match, the script writes your backup back right away. Do not restart if the result says PROBLEM.",
                how,
            ),
            confirm = "Flash", danger = true,
            extraChecks = listOf(
                "My boot backup is saved (step 2) and I copied it off the device.",
                "I patched init_boot_$slot of this device in the official Magisk app.",
            ),
            onConfirm = onConfirm, onDismiss = onDismiss,
        )
        0 -> RiskDialog(
            title = "Put stock init_boot back?",
            body = listOf(
                "This writes Download/RetroidRoot/boot-backup/init_boot_$slot.img to init_boot_$slot and compares it with the backup.",
                "After a restart the device is no longer rooted, and Magisk modules (like NPU at boot) stop working.",
                how,
            ),
            confirm = "Restore", danger = true,
            extraChecks = listOf("The backup in Download/RetroidRoot/boot-backup is from this device."),
            onConfirm = onConfirm, onDismiss = onDismiss,
        )
        2 -> RiskDialog(
            title = "Back up the boot partitions?",
            body = listOf("Reads the boot partitions of both slots and saves them with checksums in Download/RetroidRoot/boot-backup. Nothing on the partitions is changed.", how),
            confirm = "Back up", onConfirm = onConfirm, onDismiss = onDismiss,
        )
        else -> RiskDialog(
            title = "Run ${step.title.lowercase()}?",
            body = listOf("${step.desc}", how),
            confirm = "Run", onConfirm = onConfirm, onDismiss = onDismiss,
        )
    }
}

/** Before an AYN update: put stock init_boot back, then update; after it: start over on the new firmware. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdateCard(vm: AppViewModel, s: DeviceStatus, busy: String?, onPrepare: () -> Unit, onStartOver: () -> Unit) {
    val x = LocalExtra.current
    val idle = busy == null
    AppCard {
        Row {
            LeadIcon(Icons.Rounded.SystemUpdate, if (s.firmwareChanged) Tone.WARN else if (s.stockRestored) Tone.OK else Tone.PRIMARY)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (s.firmwareChanged) "After the update" else "Before an AYN update", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    if (s.stockRestored && !s.firmwareChanged) ToneChip("Ready", Tone.OK)
                }
                Text(
                    when {
                        s.firmwareChanged -> "Updated from ${shortFirmware(s.kit.backupFirmware)} to ${shortFirmware(s.firmware)}. Start over, then do the steps again to root this firmware. The NPU module stays off until this kernel is tested."
                        s.stockRestored -> "Stock init_boot is back. Install the update now. Root stays until the restart. Afterwards, come back here and tap Start over."
                        else -> "AYN's update most likely fails while init_boot holds Magisk. 1. Prepare puts the stock init_boot back. 2. Install the update. 3. Come back here and tap Start over."
                    },
                    fontSize = 12.5.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
                MonoText("firmware ${shortFirmware(s.firmware)} · backup ${if (s.kit.backup) shortFirmware(s.kit.backupFirmware) else "none"}",
                    Modifier.padding(top = 6.dp), color = if (s.firmwareChanged) x.warn else MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        s.firmwareChanged -> BusyButton("Start over", Icons.Rounded.RestartAlt, onStartOver, busy = busy == "startover", enabled = idle, style = "filled")
                        !s.stockRestored -> BusyButton("Prepare", Icons.Rounded.RestartAlt, onPrepare,
                            busy = busy == "step0", enabled = idle && s.kit.backup, style = "filled", danger = true)
                        else -> Unit
                    }
                    if (!s.firmwareChanged) BusyButton("System update", Icons.Rounded.OpenInNew, { vm.openSystemUpdate() }, enabled = idle,
                        style = if (s.stockRestored) "filled" else "tonal")
                }
                if (!s.kit.backup) Text("Needs a boot backup (step 2).", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun ProgressCard(done: Int) {
    var open by remember { mutableStateOf(false) }
    val p by animateFloatAsState(done / 6f, tween(600), label = "p")
    val chev by animateFloatAsState(if (open) 180f else 0f, tween(300), label = "chev")
    AppCard(Modifier.padding(top = 0.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Progress", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            ToneChip("$done of 6", Tone.PRIMARY)
        }
        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(4.dp)))
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(8.dp)).clickable { open = !open }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("How this works without root", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.rotate(chev), tint = MaterialTheme.colorScheme.primary)
        }
        Collapsible(open) {
            Column(Modifier.padding(top = 4.dp)) {
                listOf(
                    "Android does not let apps start AYN's root runner, so the app copies the step's script to Download and opens Handheld Settings.",
                    "In Advanced › Run script as Root you pick the file the app names. AYN's runner executes it as root.",
                    "The app follows the result file and shows it here line by line.",
                ).forEachIndexed { i, t ->
                    Row(Modifier.padding(top = 6.dp)) {
                        Box(Modifier.size(20.dp).clip(CircleShape).background(LocalExtra.current.surf3), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(t, fontSize = 12.5.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun StepItem(step: RootStep, state: StepState, last: Boolean, actions: @Composable () -> Unit) {
    val x = LocalExtra.current
    val cs = MaterialTheme.colorScheme
    val circle by animateColorAsState(
        when (state) { StepState.DONE -> x.ok; StepState.ACTIVE -> cs.primary; StepState.FAILED -> x.err; StepState.TODO -> x.surf3 }, tween(400), label = "c",
    )
    val onCircle = when (state) { StepState.TODO -> cs.onSurfaceVariant; else -> cs.surface }
    val line by animateColorAsState(if (state == StepState.DONE) x.ok else x.outlineV, tween(400), label = "l")
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.width(36.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(circle), contentAlignment = Alignment.Center) {
                when (state) {
                    StepState.DONE -> Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = onCircle)
                    StepState.FAILED -> Icon(Icons.Rounded.Close, null, Modifier.size(18.dp), tint = onCircle)
                    else -> Text("${step.n}", fontWeight = FontWeight.Bold, color = onCircle)
                }
            }
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(line))
        }
        Spacer(Modifier.width(12.dp))
        Surface(
            Modifier.weight(1f).padding(bottom = 10.dp).animateContentSize(),
            shape = RoundedCornerShape(16.dp),
            color = if (state == StepState.ACTIVE) x.surf2 else x.surf1,
            border = BorderStroke(1.dp, if (state == StepState.ACTIVE) cs.primary.copy(alpha = 0.55f) else x.outlineV),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(step.title, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                    when (state) {
                        StepState.DONE -> ToneChip("Done", Tone.OK)
                        StepState.ACTIVE -> ToneChip("Next", Tone.PRIMARY)
                        StepState.FAILED -> ToneChip("Stopped", Tone.ERR)
                        StepState.TODO -> Unit
                    }
                }
                Text(step.desc, fontSize = 12.5.sp, lineHeight = 18.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                actions()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepActions(vm: AppViewModel, s: DeviceStatus, step: RootStep, state: StepState, busy: String?, ask: (RootStep) -> Unit) {
    val x = LocalExtra.current
    val idle = busy == null
    when (step.n) {
        3 -> {
            val rel by vm.magiskRelease.collectAsStateWithLifecycle()
            val progress by vm.magiskProgress.collectAsStateWithLifecycle()
            val file by vm.magiskFile.collectAsStateWithLifecycle()
            val installed = s.magiskApp
            MonoText("Patch: Download/RetroidRoot/boot-backup/init_boot_${s.slotLetter}.img", Modifier.padding(top = 6.dp))
            s.kit.patched?.let { MonoText("Found: Download/$it", Modifier.padding(top = 2.dp), color = x.ok) }
            Text(
                when {
                    installed != null -> "Magisk app $installed is installed."
                    rel != null -> "Official Magisk ${rel!!.version} from GitHub (${rel!!.size / 1024 / 1024} MB). Tested with ${Magisk.TESTED}."
                    else -> "Official Magisk from github.com/topjohnwu/Magisk. Tested with ${Magisk.TESTED}."
                },
                fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
            )
            progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(4.dp))) }
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (file == null) BusyButton("Download Magisk", Icons.Rounded.Download, { vm.downloadMagisk() },
                    busy = busy == "magisk" && progress != null, enabled = idle, style = if (installed == null) "filled" else "outline")
                else BusyButton("Install Magisk", Icons.Rounded.InstallMobile, { vm.installMagisk() },
                    busy = busy == "magisk", enabled = idle, style = "filled")
                if (installed != null) BusyButton("Open Magisk", Icons.Rounded.OpenInNew, { vm.openMagisk() }, style = "tonal")
                BusyButton("Find patched image", Icons.Rounded.Search, { vm.findPatched() }, busy = busy == "find", enabled = idle, style = "text")
            }
        }
        5 -> {
            if (state != StepState.DONE) FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BusyButton("Check again", Icons.Rounded.Shield, { vm.refresh() }, enabled = idle, style = "tonal")
            }
        }
        else -> {
            MonoText("${via(s)} → ${step.launcher} · result: Download/${step.result}", Modifier.padding(top = 6.dp))
            if (step.n == 4) s.kit.flashResult?.let { MonoText(it, Modifier.padding(top = 4.dp), color = if (it.startsWith("RESULT: OK")) x.ok else x.err) }
            if (step.n == 6) s.kit.allowResult?.let { MonoText(it, Modifier.padding(top = 4.dp), color = if (it.startsWith("RESULT: OK")) x.ok else x.err) }
            val canRun = idle && (s.rooted || s.fileAccess)
            val show = state == StepState.ACTIVE || state == StepState.FAILED || (state == StepState.DONE && !step.risky)
            if (show) FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BusyButton(
                    if (state == StepState.DONE) "Run again" else if (s.rooted) "Run" else "Run via Settings",
                    Icons.Rounded.PlayArrow, { ask(step) }, busy = busy == "step${step.n}", enabled = canRun,
                    style = if (state == StepState.DONE) "tonal" else "filled", danger = step.risky,
                )
                if (step.n == 6 && !s.rooted && s.magiskNoPrompt && s.magiskApp != null)
                    BusyButton("Open Magisk", Icons.Rounded.OpenInNew, { vm.openMagiskSuperuser() }, enabled = idle, style = "tonal")
            }
        }
    }
}
