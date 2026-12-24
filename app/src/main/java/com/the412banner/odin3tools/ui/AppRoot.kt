package com.the412banner.odin3tools.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Thermostat
import com.the412banner.odin3tools.core.Tools
import com.the412banner.odin3tools.ui.screens.BackupScreen
import com.the412banner.odin3tools.ui.screens.SpecScreen
import com.the412banner.odin3tools.ui.screens.MonitorScreen
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.rounded.SystemUpdate
import com.the412banner.odin3tools.BuildConfig
import com.the412banner.odin3tools.core.Updater
import com.the412banner.odin3tools.ui.components.AppDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import com.the412banner.odin3tools.ui.components.toneColors
import com.the412banner.odin3tools.ui.components.textRoom
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.the412banner.odin3tools.core.DeviceStatus
import com.the412banner.odin3tools.core.RootVia
import com.the412banner.odin3tools.ui.components.CheckLine
import com.the412banner.odin3tools.ui.components.ToneChip
import com.the412banner.odin3tools.ui.components.Tone
import com.the412banner.odin3tools.ui.screens.AboutScreen
import com.the412banner.odin3tools.ui.screens.HomeScreen
import com.the412banner.odin3tools.ui.screens.LogsScreen
import com.the412banner.odin3tools.ui.screens.NpuScreen
import com.the412banner.odin3tools.ui.screens.RootScreen
import com.the412banner.odin3tools.ui.screens.TestsScreen
import com.the412banner.odin3tools.ui.theme.LocalExtra
import kotlinx.coroutines.launch

enum class Screen(val label: String, val icon: ImageVector, val title: String, val sub: String) {
    HOME("Home", Icons.Rounded.Home, "O3P Tools", "Status and quick actions"),
    ROOT("Root", Icons.Rounded.Shield, "Root kit", "Magisk without a PC"),
    NPU("NPU", Icons.Rounded.Memory, "NPU", "${Tools.npu.hexagon} (CDSP)"),
    TESTS("Tests", Icons.Rounded.Science, "Tests", "NPU and device checks"),
    MONITOR("Monitor", Icons.Rounded.Thermostat, "Monitor", "Temperatures, clocks, game log"),
    SPEC("Spec sheet", Icons.Rounded.Description, "Spec sheet", "This device as a web page"),
    BACKUP("Backup", Icons.Rounded.Save, "Boot backup", "Boot partitions to a folder"),
    LOGS("Logs", Icons.Rounded.Terminal, "Live logs", "Kernel, logcat, tool output"),
    ABOUT("About", Icons.Rounded.Info, "About", "Version, updates, credits"),
}

/** Bottom bar (portrait): five pages. The side rail (landscape) shows every page. */
private val NAV = listOf(Screen.HOME, Screen.ROOT, Screen.NPU, Screen.MONITOR, Screen.LOGS)
private val RAIL = listOf(Screen.HOME, Screen.ROOT, Screen.NPU, Screen.TESTS, Screen.MONITOR, Screen.LOGS, Screen.SPEC, Screen.BACKUP)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: AppViewModel) {
    val disclaimerOk by vm.disclaimerOk.collectAsStateWithLifecycle()
    AnimatedContent(disclaimerOk, transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(200)) }, label = "gate") { ok ->
        if (!ok) DisclaimerScreen(vm::acceptDisclaimer) else MainShell(vm)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainShell(vm: AppViewModel) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    val snack = remember { SnackbarHostState() }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by vm.status.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val handoff by vm.handoff.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is UiEvent.Snack -> scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(e.message) }
                is UiEvent.Open -> runCatching { ctx.startActivity(e.intent) }
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    val go: (Screen) -> Unit = { screen = it }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Side rail when the screen is wide or held sideways; two panes only when there is real room for text.
        val rail = maxWidth >= 600.dp || maxWidth > maxHeight
        val content = maxWidth - if (rail) 80.dp else 0.dp
        val wide = textRoom(content) >= 560.dp
        val tightBar = textRoom(content) < 400.dp
        val showSub = !tightBar && LocalDensity.current.fontScale <= 1.15f
        val shortRail = maxHeight < 480.dp
        Row(Modifier.fillMaxSize()) {
            if (rail) AppRail(screen, go, status, shortRail)
            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(screen.title, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (showSub) Text(screen.sub, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        actions = {
                            RootChip(status, iconOnly = tightBar)
                            RefreshButton(refreshing) { vm.refresh() }
                            if (!rail) IconButton({ screen = Screen.ABOUT }) { Icon(Icons.Rounded.Info, "About") }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    )
                },
                bottomBar = { if (!rail) AppNavBar(screen, go, status) },
                snackbarHost = { SnackbarHost(snack) },
            ) { pad ->
                Column(Modifier.padding(pad).fillMaxSize()) {
                    var hidden by remember(handoff) { mutableStateOf(false) }
                    AnimatedVisibility(handoff != null && hidden, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        WaitingBar(handoff?.file ?: "", vm::openSettings, vm::cancelAction)
                    }
                    AnimatedContent(
                        targetState = screen,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        transitionSpec = {
                            val enter = if (wide) slideInHorizontally(tween(360)) { it / 16 } else slideInVertically(tween(360)) { it / 20 }
                            (fadeIn(tween(300, delayMillis = 60)) + enter) togetherWith fadeOut(tween(120))
                        },
                        label = "screen",
                    ) { s ->
                        when (s) {
                            Screen.HOME -> HomeScreen(vm, wide, go)
                            Screen.ROOT -> RootScreen(vm, wide)
                            Screen.NPU -> NpuScreen(vm, wide, go)
                            Screen.TESTS -> TestsScreen(vm, wide)
                            Screen.LOGS -> LogsScreen(vm, wide)
                            Screen.MONITOR -> MonitorScreen(wide)
                            Screen.SPEC -> SpecScreen(wide = wide)
                            Screen.BACKUP -> BackupScreen(wide)
                            Screen.ABOUT -> AboutScreen(vm, wide)
                        }
                    }
                    val prompt by vm.updatePrompt.collectAsStateWithLifecycle()
                    prompt?.let { UpdateDialog(vm, it) }
                    val h = handoff
                    if (h != null && !hidden) HandoffDialog(h, onOpen = { hidden = true; vm.openSettings() }, onHide = { hidden = true }, onStop = vm::cancelAction)
                }
            }
        }
    }
}

@Composable
private fun RootChip(s: DeviceStatus, iconOnly: Boolean) {
    if (!s.loaded) return
    val text = if (s.rooted) (if (s.rootVia == RootVia.AYN) "AYN root" else "Magisk ${s.magiskVersion ?: ""}".trim()) else "Not rooted"
    val tone = if (s.rooted) Tone.OK else Tone.WARN
    val icon = if (s.rooted) Icons.Rounded.Shield else Icons.Rounded.Lock
    if (iconOnly) {
        val c = toneColors(tone)
        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(c.bg).padding(6.dp)) { Icon(icon, text, Modifier.size(16.dp), tint = c.fg) }
    } else ToneChip(text, tone, icon)
}

@Composable
private fun RefreshButton(spinning: Boolean, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a")
    IconButton(onClick) { Icon(Icons.Rounded.Refresh, "Refresh", Modifier.rotate(if (spinning) angle else 0f)) }
}

@Composable
private fun AppNavBar(current: Screen, go: (Screen) -> Unit, s: DeviceStatus) {
    val x = LocalExtra.current
    NavigationBar(containerColor = x.surf1, tonalElevation = 0.dp) {
        NAV.forEach { sc ->
            NavigationBarItem(
                selected = current == sc, onClick = { go(sc) },
                icon = { Icon(sc.icon, sc.label) }, label = { Text(sc.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
            )
        }
    }
}

@Composable
private fun AppRail(current: Screen, go: (Screen) -> Unit, s: DeviceStatus, short: Boolean) {
    val x = LocalExtra.current
    val logo: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.the412banner.odin3tools.R.drawable.app_logo), "O3P Tools",
            Modifier.padding(top = 8.dp, bottom = 10.dp).size(48.dp).clip(RoundedCornerShape(12.dp)),
        )
    }
    NavigationRail(modifier = Modifier.fillMaxHeight(), containerColor = x.surf1, header = if (short) null else logo) {
        val colors = NavigationRailItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer)
        val label: @Composable (String) -> Unit = { Text(it, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
        if (short) {
            // Low screen (large display size held sideways): the items scroll instead of being cut off.
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                RAIL.forEach { sc -> NavigationRailItem(current == sc, { go(sc) }, { Icon(sc.icon, sc.label) }, label = { label(sc.label) }, colors = colors) }
                NavigationRailItem(current == Screen.ABOUT, { go(Screen.ABOUT) }, { Icon(Screen.ABOUT.icon, "About") }, label = { label("About") }, colors = colors)
            }
        } else {
            RAIL.forEach { sc -> NavigationRailItem(current == sc, { go(sc) }, { Icon(sc.icon, sc.label) }, label = { label(sc.label) }, colors = colors) }
            Spacer(Modifier.weight(1f))
            NavigationRailItem(current == Screen.ABOUT, { go(Screen.ABOUT) }, { Icon(Screen.ABOUT.icon, "About") }, label = { label("About") }, colors = colors)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun WaitingBar(file: String, onOpen: () -> Unit, onStop: () -> Unit) {
    val x = LocalExtra.current
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            com.the412banner.odin3tools.ui.components.LiveDot(true)
            Spacer(Modifier.size(10.dp))
            Text("Waiting for the result of $file", fontSize = 13.sp, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSecondaryContainer)
            TextButton(onOpen) { Text("Settings") }
            TextButton(onStop) { Text("Stop", color = x.err) }
        }
    }
}

@Composable
private fun UpdateDialog(vm: AppViewModel, r: Updater.Release) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val progress by vm.updateProgress.collectAsStateWithLifecycle()
    val working = busy == "update"
    AppDialog(
        onDismissRequest = { if (!working) vm.updatePrompt.value = null },
        icon = { Icon(Icons.Rounded.SystemUpdate, null) },
        title = { Text("Update available") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("O3P Tools ${r.version} is ready (you have ${BuildConfig.VERSION_NAME}).", fontSize = 14.sp)
                if (r.notes.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(r.notes.take(2000), fontSize = 12.5.sp, lineHeight = 18.sp)
                }
                progress?.let {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { Button({ vm.installUpdate() }, enabled = !working) { Text(if (working) "Downloading…" else "Update") } },
        dismissButton = { TextButton({ vm.updatePrompt.value = null }, enabled = !working) { Text("Later") } },
    )
}

@Composable
private fun HandoffDialog(h: Handoff, onOpen: () -> Unit, onHide: () -> Unit, onStop: () -> Unit) {
    AppDialog(
        onDismissRequest = onHide,
        icon = { Icon(Icons.Rounded.OpenInNew, null) },
        title = { Text("Run it in Settings") },
        text = {
            Column {
                Text("Android does not let apps start AYN's root runner, so you pick the file there.", fontSize = 13.5.sp)
                Spacer(Modifier.height(10.dp))
                listOf(
                    "Tap Open Settings.",
                    "Go to Advanced › Run script as Root.",
                    "Pick Download/${h.file}.",
                    "Come back here. The result shows up by itself.",
                ).forEachIndexed { i, t ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Box(Modifier.size(20.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Spacer(Modifier.size(10.dp))
                        Text(t, fontSize = 13.5.sp)
                    }
                }
            }
        },
        confirmButton = { Button(onOpen) { Text("Open Settings") } },
        dismissButton = { Row { TextButton(onStop) { Text("Stop") }; TextButton(onHide) { Text("Hide") } } },
    )
}

@Composable
private fun DisclaimerScreen(onAccept: () -> Unit) {
    val x = LocalExtra.current
    val checks = remember { mutableStateListOf(false, false, false) }
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val appear = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
            androidx.compose.animation.AnimatedVisibility(visibleState = appear, enter = scaleIn(tween(500)) + fadeIn()) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(x.warnC), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Warning, null, Modifier.size(32.dp), tint = x.warn)
                }
            }
            Text("Before you start", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "These tools root the AYN Odin 3 Portal, Odin 3 and Odin 2 Portal and turn on the NPU. Read this first.",
                fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(shape = RoundedCornerShape(16.dp), color = x.surf1, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "Use these tools at your own risk. They change how your device starts and runs.",
                        "A mistake can stop the device from booting or cause data loss. Back up your data first.",
                        "Rooting and changing system behaviour can void your AYN warranty.",
                        "The authors are not liable for any damage, data loss or other problems.",
                        "This app is not made, supported or endorsed by AYN and is not affiliated with AYN.",
                        "The tools were tested on firmware Odin3Portal_V1.0.0.259_20261202 and Odin2Portal_V1.0.0.338 (the root kit also on V1.0.0.130). On Odin2Portal_EV1.0.0.473 only temporary NPU activation has been tested.",
                    ).forEach { t ->
                        Row { Text("•  ", color = x.warn); Text(t, fontSize = 13.5.sp, lineHeight = 19.sp) }
                    }
                }
            }
            CheckLine("I have read this and use these tools at my own risk.", checks[0]) { checks[0] = it }
            CheckLine("I understand rooting can void my AYN warranty.", checks[1]) { checks[1] = it }
            CheckLine("I understand the authors are not liable for any damage.", checks[2]) { checks[2] = it }
            Button(onAccept, enabled = checks.all { it }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Continue") }
        }
    }
}
