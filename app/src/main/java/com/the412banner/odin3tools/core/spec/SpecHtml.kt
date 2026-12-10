package com.the412banner.odin3tools.core.spec

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One self-contained HTML page (inline CSS, no scripts, no outside files), same look as docs/spec-sheet.html. */
object SpecHtml {

    fun build(s: SpecSheet, appVersion: String): String {
        val date = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.US).format(Date(s.time))
        val how = if (s.rooted) "read-only scan with root (${s.rootLabel})" else "read-only scan without root"
        val sb = StringBuilder(24_000)
        sb.append(
            """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(s.title)} — Spec Sheet</title>
<style>
$CSS
</style>
</head>
<body>
<main>
<header>
  <h1>${esc(s.title)}</h1>
  <p>Spec sheet · ${esc(date)} · ${esc(how)}</p>
  <div class="pills">""",
        )
        s.pills.forEach { sb.append("<span>").append(esc(it)).append("</span>") }
        sb.append("</div>\n</header>\n\n<div class=\"sheet\"><table>\n")
        s.sections.forEach { sec ->
            sb.append("  <tr class=\"band\"><td colspan=\"2\">").append(esc(sec.title)).append("</td></tr>\n")
            sec.rows.forEach { r ->
                sb.append("  <tr><td class=\"k\">").append(esc(r.key)).append("</td><td>").append(value(s, r)).append("</td></tr>\n")
            }
        }
        sb.append("</table></div>\n\n")
        thermal(sb, s)
        val unknown = s.unknown
        sb.append(
            """
<p class="foot">Made on the device with O3P Tools ${esc(appVersion)} · values read from this unit, other units or firmware may differ<br>
Serial numbers, network and Bluetooth addresses, network names and device names are left out""",
        )
        if (unknown > 0) sb.append(" · ").append(unknown).append(if (s.rooted) " fields unreadable" else " fields unreadable without root")
        sb.append(
            """<br>
<a href="https://github.com/The412Banner/Odin3Portal-Tools">Odin3Portal-Tools on GitHub</a> · not made, supported or endorsed by AYN</p>

</main>
</body>
</html>
""",
        )
        return sb.toString()
    }

    private fun value(s: SpecSheet, r: SpecRow): String {
        if (r.value == null) return "<span class=\"dash\">${esc(s.shown(r))}</span>"
        val v = esc(r.value)
        return when (r.mark) {
            Mark.GOOD -> "<span class=\"y\">✓</span> $v"
            Mark.BAD -> "<span class=\"n\">$v</span>"
            Mark.WARN -> "<span class=\"w\">$v</span>"
            Mark.NONE -> v
        }
    }

    private fun thermal(sb: StringBuilder, s: SpecSheet) {
        val t = s.thermal
        sb.append("<div class=\"sheet\"><table class=\"heat\">\n")
        sb.append("  <tr class=\"band\"><td colspan=\"4\">Temperature limits (°C)")
        if (t.zones > 0) sb.append(" — ").append(t.zones).append(" sensors, ").append(t.limits).append(" limit points")
        sb.append("</td></tr>\n")
        if (t.parts.isEmpty()) {
            sb.append("  <tr><td colspan=\"4\" class=\"dash\">").append(if (s.rooted) "not readable" else "needs root").append("</td></tr>\n")
        } else {
            sb.append("  <tr><th>Part</th><th>Slows</th><th>Hot</th><th>Critical</th></tr>\n")
            t.parts.forEach { p ->
                sb.append("  <tr><td>").append(esc(p.part)).append(" <span class=\"dash\">×").append(p.sensors).append("</span></td>")
                    .append(cell(p.slows, "c1")).append(cell(p.hot, "c3")).append(cell(p.critical, "c4")).append("</tr>\n")
            }
        }
        sb.append("</table>\n<table>\n")
        if (t.skin.isNotEmpty()) {
            sb.append("  <tr><td class=\"k\">Android skin levels</td><td><div class=\"skin\">")
            t.skin.forEachIndexed { i, l ->
                sb.append("<span class=\"s").append((i + 1).coerceAtMost(6)).append("\">").append(esc(l.name)).append(' ').append(num(l.celsius)).append("</span>")
            }
            sb.append("</div></td></tr>\n")
        } else if (!s.rooted) {
            sb.append("  <tr><td class=\"k\">Android skin levels</td><td><span class=\"dash\">needs root</span></td></tr>\n")
        }
        t.hal.forEach { (k, v) ->
            val key = if (k == "CPU" || k == "GPU" || k == "Battery") "Android $k levels" else k
            sb.append("  <tr><td class=\"k\">").append(esc(key)).append("</td><td>").append(esc(v)).append("</td></tr>\n")
        }
        t.now?.let { sb.append("  <tr><td class=\"k\">Now</td><td>").append(esc(it)).append("</td></tr>\n") }
        t.status?.let { sb.append("  <tr><td class=\"k\">Thermal status</td><td>").append(esc(it)).append("</td></tr>\n") }
        sb.append("  <tr><td class=\"k\">How to read</td><td>Kernel limits per sensor type: Slows = passive (clocks drop), Hot / Critical = the kernel's hot and shutdown points. Placeholder values of 125 °C and above are left out.</td></tr>\n")
        sb.append("</table></div>\n")
    }

    private fun cell(v: List<Int>, cls: String): String = when {
        v.isEmpty() -> "<td class=\"dash\">—</td>"
        v.size > 4 -> "<td><span class=\"c $cls\">${v.first()}</span>–<span class=\"c $cls\">${v.last()}</span></td>"
        else -> "<td>" + v.joinToString(" ") { "<span class=\"c $cls\">$it</span>" } + "</td>"
    }

    private fun num(f: Float): String = if (f == Math.round(f).toFloat()) Math.round(f).toString() else "%.1f".format(Locale.US, f)

    fun esc(s: String): String = buildString(s.length + 8) {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(c)
        }
    }

    private val CSS = """
  :root { --bg:#f3f5f8; --card:#fff; --text:#1b2130; --muted:#667085; --line:#e6e9ef; --band:#1f2a44;
          --bandtext:#fff; --zebra:#f8f9fb; --good:#17834a; --bad:#c23b2e; --warn:#b26b00; --pill:#eef1f6; }
  @media (prefers-color-scheme: dark) {
    :root { --bg:#0f1217; --card:#181c24; --text:#e8ebf1; --muted:#98a1b3; --line:#272d39; --band:#2b3a5e;
            --zebra:#1c212b; --good:#4ccb85; --bad:#f06a5c; --warn:#f0b04a; --pill:#232a36; }
  }
  * { box-sizing:border-box; }
  body { margin:0; background:var(--bg); color:var(--text);
         font:14.5px/1.45 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif; }
  main { max-width:820px; margin:0 auto; padding:14px 10px 40px; }
  header { background:linear-gradient(135deg,#1f2a44,#3a4f86); color:#fff; border-radius:14px; padding:14px 16px; }
  header h1 { margin:0; font-size:1.35rem; letter-spacing:.01em; }
  header p { margin:3px 0 10px; opacity:.85; font-size:.85rem; }
  .pills { display:flex; flex-wrap:wrap; gap:6px; }
  .pills span { background:rgba(255,255,255,.16); border-radius:999px; padding:3px 10px; font-size:.82rem; white-space:nowrap; }
  .sheet { background:var(--card); border:1px solid var(--line); border-radius:14px; overflow:hidden; margin-top:12px; }
  table { width:100%; border-collapse:collapse; }
  td, th { padding:6px 10px; border-bottom:1px solid var(--line); vertical-align:top; text-align:left; overflow-wrap:anywhere; }
  tr.band td { background:var(--band); color:var(--bandtext); font-weight:700; font-size:.8rem;
               letter-spacing:.08em; text-transform:uppercase; padding:7px 10px; border:0; }
  tr:not(.band):nth-child(even) td { background:var(--zebra); }
  td.k { width:32%; color:var(--muted); font-weight:600; font-size:.88rem; }
  .y { color:var(--good); font-weight:700; } .n { color:var(--bad); font-weight:700; } .w { color:var(--warn); font-weight:700; }
  .heat th { background:var(--zebra); color:var(--muted); font-size:.78rem; text-transform:uppercase; letter-spacing:.05em; text-align:center; }
  .heat th:first-child, .heat td:first-child { text-align:left; }
  .heat td { text-align:center; font-variant-numeric:tabular-nums; }
  .heat td:first-child { color:var(--muted); font-weight:600; font-size:.88rem; }
  .c { display:inline-block; min-width:38px; border-radius:6px; padding:1px 6px; margin:1px 0; font-weight:700; color:#fff; font-size:.86rem; }
  .c1 { background:#d39e00; color:#1b2130; } .c2 { background:#e0712c; } .c3 { background:#c8432f; } .c4 { background:#8a2a20; }
  .dash { color:var(--muted); }
  .skin { display:flex; flex-wrap:wrap; gap:5px; }
  .skin span { border-radius:6px; padding:2px 7px; font-size:.82rem; color:#fff; white-space:nowrap; }
  .s1{background:#3b7dd8}.s2{background:#2a9d8f}.s3{background:#d39e00;color:#1b2130}.s4{background:#e0712c}.s5{background:#c8432f}.s6{background:#8a2a20}
  .foot { color:var(--muted); font-size:.78rem; text-align:center; margin-top:12px; }
  a { color:inherit; text-decoration:underline; text-underline-offset:2px; }""".trimStart('\n')
}
