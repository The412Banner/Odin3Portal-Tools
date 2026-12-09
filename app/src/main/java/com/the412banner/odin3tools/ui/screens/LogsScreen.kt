package com.the412banner.odin3tools.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.the412banner.odin3tools.core.Line
import com.the412banner.odin3tools.ui.AppViewModel
import com.the412banner.odin3tools.ui.LogSource
import com.the412banner.odin3tools.ui.components.Console
import com.the412banner.odin3tools.ui.theme.LocalExtra
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val NPU_RE = Regex("cdsp|fastrpc|adsprpc|remoteproc|enable_cdsp|qcom_q6v5|qnn|htp|hexagon|odinnpu|npu", RegexOption.IGNORE_CASE)

@Composable
fun LogsScreen(vm: AppViewModel, wide: Boolean) {
    val s by vm.status.collectAsStateWithLifecycle()
    val src by vm.logSource.collectAsStateWithLifecycle()
    val x = LocalExtra.current
    var query by rememberSaveable { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf("all") }
    var npuOnly by rememberSaveable { mutableStateOf(true) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var wrap by rememberSaveable { mutableStateOf(true) }
    val buf = vm.logBuffers.getValue(src)

    DisposableEffect(Unit) {
        if (src == LogSource.APP && s.rooted) vm.selectLog(LogSource.KERNEL) else vm.startLogs()
        onDispose { vm.stopLogs() }
    }

    val filterable = src == LogSource.KERNEL || src == LogSource.LOGCAT
    val filter: (Line) -> Boolean = { l ->
        (level == "all" || (level == "W" && (l.level == 'W' || l.level == 'E' || l.level == 'F')) || (level == "E" && (l.level == 'E' || l.level == 'F'))) &&
            (!filterable || !npuOnly || NPU_RE.containsMatchIn(l.text) || NPU_RE.containsMatchIn(l.tag))
    }

    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
            items(LogSource.values().toList()) { ls ->
                val lockedSrc = ls.needsRoot && !s.rooted
                val count = vm.logBuffers.getValue(ls).lines.size
                FilterChip(
                    selected = src == ls,
                    onClick = { vm.selectLog(ls) },
                    label = { Text(if (lockedSrc) ls.label else "${ls.label}  $count") },
                    leadingIcon = if (lockedSrc) ({ Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp)) }) else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.weight(1f).height(40.dp), shape = RoundedCornerShape(50), color = x.surf2) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    FieldBox(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Filter lines", fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                        BasicTextField(
                            query, { query = it }, singleLine = true,
                            textStyle = TextStyle(fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) IconButton({ query = "" }, Modifier.size(28.dp)) { Icon(Icons.Rounded.Close, "Clear filter", Modifier.size(16.dp)) }
                }
            }
            IconButton({ paused = !paused }) { Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (paused) "Resume" else "Pause") }
            IconButton({ wrap = !wrap }) {
                Icon(Icons.Rounded.WrapText, "Wrap lines", tint = if (wrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (wide) {
                IconButton({ vm.save(fileName(src), buf.text()) }) { Icon(Icons.Rounded.Download, "Save") }
                IconButton({ vm.share(fileName(src), buf.text()) }) { Icon(Icons.Rounded.Share, "Share") }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("all" to "All", "W" to "Warnings +", "E" to "Errors").forEach { (v, l) ->
                FilterChip(selected = level == v, onClick = { level = v }, label = { Text(l, fontSize = 12.sp) })
            }
            if (filterable) FilterChip(selected = npuOnly, onClick = { npuOnly = !npuOnly }, label = { Text("NPU lines", fontSize = 12.sp) })
        }
        Console(
            buf,
            title = when (src) {
                LogSource.KERNEL -> "Kernel · dmesg -w"
                LogSource.LOGCAT -> "Logcat · threadtime"
                LogSource.MODULE -> "NPU module · npu.log"
                LogSource.ROOTKIT -> "Root kit · Download result files"
                LogSource.APP -> "App events"
            } + if (paused) " · paused" else "",
            modifier = Modifier.weight(1f),
            height = null,
            filter = filter,
            query = query,
            wrap = wrap,
            paused = paused,
            showTag = src == LogSource.LOGCAT,
            emptyText = if (src.needsRoot && !s.rooted) "Needs root" else "No lines yet",
            onSave = { vm.save(fileName(src), buf.text()) },
            onShare = { vm.share(fileName(src), buf.text()) },
        )
    }
}

private fun fileName(src: LogSource) =
    "log-${src.name.lowercase()}-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"

@Composable
private fun FieldBox(modifier: Modifier, content: @Composable () -> Unit) =
    androidx.compose.foundation.layout.Box(modifier, contentAlignment = Alignment.CenterStart) { content() }
