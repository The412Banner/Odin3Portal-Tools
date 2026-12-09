package com.the412banner.odin3tools.core

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

/** Kind of a console/log line, used for colour. */
enum class Kind { NORMAL, DIM, CMD, HEADER, OK, WARN, ERROR }

data class Line(val id: Long, val time: String, val text: String, val kind: Kind = Kind.NORMAL, val level: Char = 'I', val tag: String = "")

private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)
fun nowClock(): String = synchronized(clock) { clock.format(Date()) }

/**
 * Lines for one console or log source. Writers on any thread queue lines; [flush] (called on the
 * main thread a few times per second) moves them into the Compose list, so fast logs stay smooth.
 */
class LineBuffer(private val max: Int = 4000) {
    val lines = mutableStateListOf<Line>()
    val live = mutableStateOf(false)
    private val pending = ConcurrentLinkedQueue<Line>()
    private val nextId = AtomicLong()

    fun add(text: String, kind: Kind = Kind.NORMAL, level: Char = 'I', tag: String = "", time: String = nowClock()) {
        pending.add(Line(nextId.getAndIncrement(), time, text, kind, level, tag))
    }

    fun flush(): Int {
        if (pending.isEmpty()) return 0
        val batch = ArrayList<Line>()
        while (true) batch.add(pending.poll() ?: break)
        lines.addAll(batch)
        val over = lines.size - max
        if (over > 0) repeat(over) { lines.removeAt(0) }
        return batch.size
    }

    fun clear() {
        pending.clear()
        lines.clear()
    }

    fun text(): String = lines.joinToString("\n") { l ->
        buildString {
            append(l.time).append(' ')
            if (l.tag.isNotEmpty()) append(l.level).append(' ').append(l.tag).append(": ")
            append(l.text)
        }
    }
}

/** Classifies a result/output line for colour. */
fun classify(text: String): Kind {
    val t = text.trimStart()
    return when {
        t.startsWith("=====") || t.startsWith("== ") -> Kind.HEADER
        t.startsWith("RESULT: OK") || t.startsWith("PASS") || t.contains("NPU ON") || t.contains("NPU already ON") || t.startsWith("- Done") -> Kind.OK
        t.startsWith("RESULT: PROBLEM") || t.startsWith("STOP") || t.startsWith("FAIL") || t.startsWith("ERROR") ||
            t.contains("FAILED") || t.startsWith("!") -> Kind.ERROR
        t.startsWith("NEXT:") || t.startsWith("WARN") -> Kind.WARN
        t.startsWith("$ ") -> Kind.CMD
        else -> Kind.NORMAL
    }
}
