package com.the412banner.odin3tools.ui.screens

import androidx.compose.animation.AnimatedVisibility
import com.the412banner.odin3tools.ui.components.ProvideAppDensity
import com.the412banner.odin3tools.ui.components.FitRow
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.the412banner.odin3tools.core.NpuState
import com.the412banner.odin3tools.core.TestOptions
import com.the412banner.odin3tools.core.Tools
import com.the412banner.odin3tools.ui.AppViewModel
import com.the412banner.odin3tools.ui.TState
import com.the412banner.odin3tools.ui.TestRow
import com.the412banner.odin3tools.ui.components.AppCard
import com.the412banner.odin3tools.ui.components.Banner
import com.the412banner.odin3tools.ui.components.BusyButton
import com.the412banner.odin3tools.ui.components.Console
import com.the412banner.odin3tools.ui.components.RiskDialog
import com.the412banner.odin3tools.ui.components.SectionTitle
import com.the412banner.odin3tools.ui.components.Segmented
import com.the412banner.odin3tools.ui.components.Tone
import com.the412banner.odin3tools.ui.components.TwoPane
import com.the412banner.odin3tools.ui.theme.LocalExtra
import com.the412banner.odin3tools.ui.theme.Mono
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestsScreen(vm: AppViewModel, wide: Boolean) {
    val s by vm.status.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val tests by vm.tests.collectAsStateWithLifecycle()
    val opts by vm.testOptions.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val progress by vm.testProgress.collectAsStateWithLifecycle()
    val report by vm.lastReport.collectAsStateWithLifecycle()
    val acked by vm.diagnosticsAcked.collectAsStateWithLifecycle()
    val x = LocalExtra.current
    val scroll = rememberScrollState()
    var showOptions by remember { mutableStateOf(false) }
    var askRun by remember { mutableStateOf(false) }
    val running = busy == "tests"
    val runnable = tests.filter { it.selected && (s.rooted || !it.needsRoot) }

    LaunchedEffect(running) { if (!wide && running) scroll.animateScrollTo(scroll.maxValue) }

    TwoPane(wide, scroll, left = {
        AppCard(Modifier.padding(top = 0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${tests.size} checks", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("${runnable.size} selected · repeat ×${opts.repeat} · ${opts.process}" + if (!s.rooted) " · root unlocks the NPU checks" else "",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ showOptions = true }) { Icon(Icons.Rounded.Tune, "Test options") }
            }
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BusyButton("Run selected", Icons.Rounded.PlayArrow, { if (acked) vm.runTests() else askRun = true },
                    busy = running, enabled = busy == null && runnable.isNotEmpty())
                TextButton({ vm.selectAllTests() }, enabled = busy == null) { Text("Select all", maxLines = 1) }
            }
            val p by animateFloatAsState(progress, tween(350), label = "p")
            AnimatedVisibility(running, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(4.dp)))
            }
        }

        val done = tests.count { it.state == TState.PASS || it.state == TState.FAIL }
        val passed = tests.count { it.state == TState.PASS }
        AnimatedVisibility(!running && done > 0, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ResultRing(passed, done)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("$passed of $done passed", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("${"%.2f".format((tests.sumOf { it.ms ?: 0L }) / 1000f)} s · repeat ×${opts.repeat}", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                    BusyButton("Save report", Icons.Rounded.Download, { vm.save("test-report-$stamp.txt", report ?: vm.testConsole.text()) }, style = "tonal")
                    BusyButton("Share", Icons.Rounded.Share, { vm.share("test-report-$stamp.txt", report ?: vm.testConsole.text()) }, style = "outline")
                }
            }
        }

        AppCard {
            tests.forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(color = x.outlineV)
                TestLine(t, locked = t.needsRoot && !s.rooted, enabled = busy == null) { vm.toggleTest(t.id) }
            }
        }
        if (s.rooted && s.npu != NpuState.RUNNING) Banner(Tone.WARN, Icons.Rounded.Warning, null,
            "The NPU is off, so the NPU checks will fail. Turn it on in the NPU tab first.")
        if (!Tools.hasCheckTools()) Banner(Tone.WARN, Icons.Rounded.Warning, null, "npu_check is missing from this build; the capability checks will fail.")

        if (history.isNotEmpty()) {
            SectionTitle("Earlier runs")
            AppCard {
                val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                history.take(5).forEachIndexed { i, h ->
                    if (i > 0) HorizontalDivider(color = x.outlineV)
                    Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (h.passed == h.total) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel, null, Modifier.size(20.dp),
                            tint = if (h.passed == h.total) x.ok else x.err)
                        Spacer(Modifier.width(10.dp))
                        Text(fmt.format(Date(h.time)), fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("${h.passed}/${h.total} · ${"%.1f".format(h.ms / 1000f)} s", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }, right = { fill ->
        Console(
            vm.testConsole, "Test output", modifier = if (fill) Modifier.weight(1f) else Modifier, height = if (fill) null else 300.dp,
            onSave = { vm.save("test-output.txt", vm.testConsole.text()) }, onShare = { vm.share("test-output.txt", vm.testConsole.text()) },
        )
    })

    if (askRun) RiskDialog(
        title = "Run the checks?",
        body = listOf(
            "The NPU checks run small test tools (npu_ping, npu_check) as root. They read the NPU state and open a stock NPU code module. They change nothing.",
            "You are asked once per app start.",
        ),
        confirm = "Run", onConfirm = { vm.ackDiagnostics(); vm.runTests() }, onDismiss = { askRun = false },
    )

    if (showOptions) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        ModalBottomSheet(onDismissRequest = { showOptions = false }, sheetState = sheet) {
            ProvideAppDensity {
                OptionsSheet(opts, onChange = vm::setTestOptions, onDone = { scope.launch { sheet.hide() }.invokeOnCompletion { showOptions = false } })
            }
        }
    }
}

@Composable
private fun TestLine(t: TestRow, locked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val x = LocalExtra.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled && !locked, onClick = onToggle).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = t.selected && !locked, onCheckedChange = { onToggle() }, enabled = enabled && !locked)
        Column(Modifier.weight(1f)) {
            Text(t.title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(if (locked) "Needs root" else t.desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(t.ms?.let { "$it ms" } ?: "", fontFamily = Mono, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
            Crossfade(t.state, label = "st") { st ->
                val pop by animateFloatAsState(if (st == TState.PASS || st == TState.FAIL) 1f else 0.6f, spring(dampingRatio = 0.4f), label = "pop")
                when (st) {
                    TState.RUNNING -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.5.dp)
                    TState.PASS -> Icon(Icons.Rounded.CheckCircle, "pass", Modifier.size(22.dp).scale(pop), tint = x.ok)
                    TState.FAIL -> Icon(Icons.Rounded.Cancel, "fail", Modifier.size(22.dp).scale(pop), tint = x.err)
                    TState.SKIP -> Icon(Icons.Rounded.Block, "skipped", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    TState.IDLE -> Icon(Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun ResultRing(passed: Int, total: Int) {
    val x = LocalExtra.current
    val frac by animateFloatAsState(if (total == 0) 0f else passed.toFloat() / total, tween(900), label = "ring")
    val color = if (passed == total) x.ok else x.warn
    val bg = x.surf3
    Canvas(Modifier.size(56.dp)) {
        val w = 6.dp.toPx()
        val sz = Size(size.width - w, size.height - w)
        val tl = Offset(w / 2, w / 2)
        drawArc(bg, 0f, 360f, false, tl, sz, style = Stroke(w))
        drawArc(color, -90f, 360f * frac, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable
private fun OptionsSheet(o: TestOptions, onChange: (TestOptions) -> Unit, onDone: () -> Unit) {
    var lib by remember { mutableStateOf(o.libPath) }
    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
        Text("Test options", fontSize = 20.sp, fontWeight = FontWeight.Medium)
        OptRow("Repeat", "Run each check this many times") {
            Segmented(listOf("1" to "1×", "5" to "5×", "20" to "20×"), o.repeat.toString(), { onChange(o.copy(repeat = it.toInt())) })
        }
        OptRow("NPU process", "Signed (system) or unsigned (what apps use)") {
            Segmented(listOf("signed" to "Signed", "unsigned" to "Unsigned", "both" to "Both"), o.process, { onChange(o.copy(process = it)) })
        }
        OptRow("Stop at first failure", null) { Switch(o.stopOnFail, { onChange(o.copy(stopOnFail = it)) }) }
        OptRow("Save a report after each run", "Download/OdinTools/test-report-*.txt") { Switch(o.saveReport, { onChange(o.copy(saveReport = it)) }) }
        Text("NPU library path", fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 14.dp))
        Text("ADSP_LIBRARY_PATH for the test tools", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            lib, { lib = it; onChange(o.copy(libPath = it)) }, Modifier.fillMaxWidth().padding(top = 6.dp),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        )
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
            TextButton({ lib = Tools.DEFAULT_LIB_PATH; onChange(TestOptions()) }) { Text("Reset") }
            Spacer(Modifier.width(8.dp))
            androidx.compose.material3.Button(onDone) { Text("Done") }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun OptRow(title: String, sub: String?, control: @Composable () -> Unit) {
    Box(Modifier.padding(vertical = 10.dp)) {
        FitRow(control = control, controlWidth = 190.dp) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (sub != null) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
