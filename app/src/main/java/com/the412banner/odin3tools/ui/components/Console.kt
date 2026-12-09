package com.the412banner.odin3tools.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.the412banner.odin3tools.core.Kind
import com.the412banner.odin3tools.core.Line
import com.the412banner.odin3tools.core.LineBuffer
import com.the412banner.odin3tools.ui.theme.LocalExtra
import com.the412banner.odin3tools.ui.theme.Mono
import kotlinx.coroutines.launch

@Composable
fun LiveDot(live: Boolean) {
    val x = LocalExtra.current
    val t = rememberInfiniteTransition(label = "live")
    val a by t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(8.dp).clip(CircleShape).background(if (live) x.ok else x.consoleDim).alpha(if (live) a else 1f))
}

/**
 * Terminal-style list of [buf]. Follows new lines while the view is at the bottom; scrolling up
 * stops following and shows a "Latest" button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Console(
    buf: LineBuffer,
    title: String,
    modifier: Modifier = Modifier,
    height: Dp? = 260.dp,
    filter: ((Line) -> Boolean)? = null,
    query: String = "",
    wrap: Boolean = true,
    paused: Boolean = false,
    showTag: Boolean = false,
    emptyText: String = "Output shows here while a tool runs",
    onSave: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onClear: (() -> Unit)? = { buf.clear() },
) {
    val x = LocalExtra.current
    val clipboard = LocalClipboardManager.current
    val live by buf.live
    val shownLive by remember(filter, query) {
        derivedStateOf {
            val q = query.trim()
            buf.lines.filter { l -> (filter == null || filter(l)) && (q.isEmpty() || l.text.contains(q, true) || l.tag.contains(q, true)) }
        }
    }
    val frozen = remember(paused) { if (paused) shownLive.toList() else null }
    val shown = frozen ?: shownLive
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var follow by remember { mutableStateOf(true) }
    val atEnd by remember {
        derivedStateOf {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount == 0 || last >= info.totalItemsCount - 1
        }
    }
    LaunchedEffect(atEnd, state.isScrollInProgress) { if (state.isScrollInProgress) follow = atEnd }
    LaunchedEffect(shown.size, follow) { if (follow && shown.isNotEmpty()) state.scrollToItem(shown.size - 1) }

    Surface(
        modifier = modifier.fillMaxWidth().padding(top = 12.dp),
        shape = RoundedCornerShape(16.dp),
        color = x.console,
        border = BorderStroke(1.dp, Color(0xFF1F262D)),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(x.consoleHead).padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiveDot(live && !paused)
                Spacer(Modifier.width(8.dp))
                Text(title, color = x.cHead, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${shown.size}", color = x.consoleDim, fontFamily = Mono, fontSize = 11.sp)
                HeadButton(Icons.Rounded.ContentCopy, "Copy") { clipboard.setText(AnnotatedString(shown.joinToString("\n") { "${it.time} ${it.text}" })) }
                if (onSave != null) HeadButton(Icons.Rounded.Download, "Save", onSave)
                if (onShare != null) HeadButton(Icons.Rounded.Share, "Share", onShare)
                if (onClear != null) HeadButton(Icons.Rounded.Delete, "Clear", onClear)
            }
            Box(if (height != null) Modifier.fillMaxWidth().height(height) else Modifier.fillMaxSize()) {
                LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                    items(shown, key = { it.id }) { l -> ConsoleRow(l, query, wrap, showTag) }
                }
                if (shown.isEmpty()) Text(emptyText, color = x.consoleDim, fontSize = 12.5.sp, modifier = Modifier.align(Alignment.Center).padding(16.dp))
                JumpButton(!follow && shown.isNotEmpty(), Modifier.align(Alignment.BottomEnd).padding(12.dp)) {
                    scope.launch { state.animateScrollToItem(maxOf(0, shown.size - 1)); follow = true }
                }
            }
        }
    }
}

@Composable
private fun HeadButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    val x = LocalExtra.current
    IconButton(onClick, Modifier.size(36.dp)) { Icon(icon, desc, Modifier.size(18.dp), tint = x.consoleDim.copy(alpha = 1f)) }
}

@Composable
private fun ConsoleRow(l: Line, query: String, wrap: Boolean, showTag: Boolean) {
    val x = LocalExtra.current
    val color = when (l.kind) {
        Kind.OK -> x.cOk; Kind.ERROR -> x.cErr; Kind.WARN -> x.cWarn; Kind.CMD -> x.cCmd; Kind.HEADER -> x.cHead
        Kind.DIM -> x.consoleDim; Kind.NORMAL -> x.consoleOn
    }
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = x.consoleDim)) { append(l.time); append(' ') }
        if (showTag && l.tag.isNotEmpty()) withStyle(SpanStyle(color = x.consoleDim)) { append(l.level); append(' '); append(l.tag.take(16).padEnd(16)); append(' ') }
        val q = query.trim()
        val body = l.text
        withStyle(SpanStyle(color = color, fontWeight = if (l.kind == Kind.HEADER) FontWeight.SemiBold else FontWeight.Normal)) {
            if (q.isEmpty()) append(body) else {
                var i = 0
                while (i < body.length) {
                    val j = body.indexOf(q, i, ignoreCase = true)
                    if (j < 0) { append(body.substring(i)); break }
                    append(body.substring(i, j))
                    withStyle(SpanStyle(background = Color(0xFFFFD27A), color = Color(0xFF1B1400))) { append(body.substring(j, j + q.length)) }
                    i = j + q.length
                }
            }
        }
    }
    Text(
        text, fontFamily = Mono, fontSize = 11.5.sp, lineHeight = 17.sp,
        softWrap = wrap, maxLines = if (wrap) Int.MAX_VALUE else 1, overflow = if (wrap) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
}

/** "Latest" button; its own function so AnimatedVisibility is not called inside a layout scope. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JumpButton(visible: Boolean, modifier: Modifier, onClick: () -> Unit) {
    AnimatedVisibility(
        visible, modifier = modifier,
        enter = slideInVertically { it * 2 } + fadeIn(), exit = slideOutVertically { it * 2 } + fadeOut(),
    ) {
        Surface(onClick = onClick, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary, shadowElevation = 4.dp) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ArrowDownward, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(6.dp))
                Text("Latest", color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
