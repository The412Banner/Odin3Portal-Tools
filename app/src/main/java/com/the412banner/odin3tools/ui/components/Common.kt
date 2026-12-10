package com.the412banner.odin3tools.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.the412banner.odin3tools.ui.theme.LocalExtra
import com.the412banner.odin3tools.ui.theme.Mono

enum class Tone { OK, WARN, ERR, PRIMARY, NEUTRAL, INFO }

data class ToneColors(val fg: Color, val bg: Color)

@Composable
fun toneColors(t: Tone): ToneColors {
    val x = LocalExtra.current
    val cs = MaterialTheme.colorScheme
    return when (t) {
        Tone.OK -> ToneColors(x.ok, x.okC)
        Tone.WARN -> ToneColors(x.warn, x.warnC)
        Tone.ERR -> ToneColors(x.err, x.errC)
        Tone.PRIMARY -> ToneColors(cs.onPrimaryContainer, cs.primaryContainer)
        Tone.INFO -> ToneColors(cs.secondary, cs.secondaryContainer)
        Tone.NEUTRAL -> ToneColors(cs.onSurfaceVariant, x.surf3)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier = modifier.padding(start = 2.dp, top = 18.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp, fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
    )
}

@Composable
fun AppCard(modifier: Modifier = Modifier, tonal: Boolean = false, border: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val x = LocalExtra.current
    Surface(
        modifier = modifier.fillMaxWidth().padding(top = 12.dp),
        shape = RoundedCornerShape(18.dp),
        color = if (tonal) x.surf2 else x.surf1,
        border = BorderStroke(1.dp, border ?: x.outlineV),
    ) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun ToneChip(text: String, tone: Tone, icon: ImageVector? = null, wrap: Boolean = false) {
    val c = toneColors(tone)
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(c.bg).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(14.dp), tint = c.fg); Spacer(Modifier.width(5.dp)) }
        Text(text, color = c.fg, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = if (wrap) 3 else 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun LeadIcon(icon: ImageVector, tone: Tone = Tone.NEUTRAL, size: Int = 40) {
    val c = toneColors(tone)
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.3f).dp)).background(c.bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size((size / 2).dp), tint = c.fg)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Banner(tone: Tone, icon: ImageVector, title: String?, text: String, modifier: Modifier = Modifier, action: (@Composable RowScope.() -> Unit)? = null) {
    val c = toneColors(tone)
    Surface(modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(16.dp), color = c.bg) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Icon(icon, null, Modifier.size(20.dp), tint = c.fg)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (title != null) Text(title, color = c.fg, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                Text(text, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f), fontSize = 12.5.sp, lineHeight = 18.sp)
                if (action != null) {
                    // Tonal buttons use secondaryContainer, the same colour as an INFO banner: tint them with the banner colour.
                    val cs = MaterialTheme.colorScheme
                    MaterialTheme(colorScheme = cs.copy(secondaryContainer = c.fg.copy(alpha = 0.22f).compositeOver(c.bg), onSecondaryContainer = c.fg)) {
                        FlowRow(
                            Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) { action() }
                    }
                }
            }
        }
    }
}

@Composable
fun StatusTile(icon: ImageVector, label: String, value: String, detail: String?, tone: Tone?, modifier: Modifier = Modifier) {
    val x = LocalExtra.current
    val valueColor by animateColorAsState(
        when (tone) { Tone.OK -> x.ok; Tone.WARN -> x.warn; Tone.ERR -> x.err; else -> MaterialTheme.colorScheme.onSurface },
        tween(400), label = "tile",
    )
    Surface(modifier.heightIn(min = 84.dp), shape = RoundedCornerShape(16.dp), color = x.surf1, border = BorderStroke(1.dp, x.outlineV)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                Spacer(Modifier.width(6.dp))
                Text(label, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 1)
            }
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun BusyButton(
    text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier,
    busy: Boolean = false, enabled: Boolean = true, style: String = "filled", danger: Boolean = false,
) {
    val content: @Composable RowScope.() -> Unit = {
        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = LocalContentColorSafe())
        else if (icon != null) Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (busy) "Working…" else text, maxLines = 1)
    }
    val en = enabled && !busy
    when (style) {
        "tonal" -> FilledTonalButton(onClick, modifier, enabled = en, content = content)
        "outline" -> OutlinedButton(
            onClick, modifier, enabled = en,
            colors = if (danger) ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.outlinedButtonColors(),
            border = if (danger) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)) else ButtonDefaults.outlinedButtonBorder,
            content = content,
        )
        "text" -> TextButton(onClick, modifier, enabled = en, content = content)
        else -> Button(
            onClick, modifier, enabled = en,
            colors = if (danger) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
            content = content,
        )
    }
}

@Composable
private fun LocalContentColorSafe(): Color = androidx.compose.material3.LocalContentColor.current

@Composable
fun CheckLine(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = onChange)
        Text(text, fontSize = 13.5.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
    }
}

const val OWN_RISK = "I understand the risk and use this at my own risk. The authors are not liable for any damage."

/**
 * Warning dialog for anything that runs as root. The confirm button stays off until every
 * box (always including [OWN_RISK]) is ticked.
 */
@Composable
fun RiskDialog(
    title: String,
    body: List<String>,
    confirm: String,
    danger: Boolean = false,
    extraChecks: List<String> = emptyList(),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val checks = remember(title) { mutableStateListOf<Boolean>().apply { repeat(extraChecks.size + 1) { add(false) } } }
    val all = checks.all { it }
    val x = LocalExtra.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Warning, null, tint = if (danger) x.err else x.warn) },
        title = { Text(title) },
        text = {
            val sc = rememberScrollState()
            Box {
            Column(Modifier.verticalScroll(sc)) {
                body.forEach { Text(it, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(bottom = 8.dp)) }
                Surface(shape = RoundedCornerShape(12.dp), color = x.warnC, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        "Use at your own risk. This changes how the device runs; a mistake can stop it from booting or cause data loss. Rooting can void your AYN warranty. Not made, supported or endorsed by AYN.",
                        color = x.warn, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(10.dp),
                    )
                }
                extraChecks.forEachIndexed { i, t -> CheckLine(t, checks[i + 1]) { checks[i + 1] = it } }
                CheckLine(OWN_RISK, checks[0]) { checks[0] = it }
            }
            // With a large font the tick boxes can be below the fold: show that there is more.
            if (sc.canScrollForward) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(44.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainerHigh))),
                contentAlignment = Alignment.BottomCenter,
            ) { Icon(Icons.Rounded.KeyboardArrowDown, "More below", tint = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            Button(
                onClick = { onDismiss(); onConfirm() }, enabled = all,
                colors = if (danger) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun Collapsible(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = expandVertically(tween(320)) + fadeIn(), exit = shrinkVertically(tween(240)) + fadeOut()) { content() }
}

@Composable
fun Dot(color: Color, size: Int = 8) = Box(Modifier.size(size.dp).clip(CircleShape).background(color))

@Composable
fun MonoText(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)) =
    Text(text, modifier = modifier, fontFamily = Mono, fontSize = 11.5.sp, lineHeight = 16.sp, color = color)
