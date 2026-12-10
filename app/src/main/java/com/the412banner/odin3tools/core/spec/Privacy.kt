package com.the412banner.odin3tools.core.spec

/**
 * Removes personal values from text that goes into the spec sheet: exact tokens read from the device
 * (serial numbers, device and Bluetooth names the user set) and anything that looks like a MAC, IP,
 * e-mail address, SSID/serial field or a long hex ID.
 */
class Privacy(tokens: Collection<String>, identity: Collection<String>) {
    private val tokens: List<String> = tokens.asSequence()
        .map { it.trim().trim('"') }
        .filter { t ->
            t.length >= 4 && !t.equals("null", true) && !t.contains("exception", true) &&
                // A device name left at its default is the model name: keep the model readable.
                identity.none { id -> id.isNotBlank() && (id.equals(t, true) || id.contains(t, true)) }
        }
        .distinct()
        .sortedByDescending { it.length }
        .toList()

    fun clean(s: String): String {
        var out = s
        for (t in tokens) out = out.replace(t, HIDDEN, ignoreCase = true)
        for (r in PATTERNS) out = r.replace(out, HIDDEN)
        return out
    }

    companion object {
        const val HIDDEN = "[hidden]"

        private val PATTERNS = listOf(
            Regex("(?i)\\b(b?ssid|serial(_?no)?|imei|meid|iccid|android_id)\\s*[:=]\\s*\"?[^\",;\\s]*\"?"),
            Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)*\\.[A-Za-z]{2,}"),
            Regex("(?i)\\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\\b"),
            Regex("(?i)(?<![\\w:])([0-9a-f]{1,4}:){5,7}[0-9a-f]{1,4}(?![\\w:])"),
            Regex("(?i)(?<![\\w:])([0-9a-f]{1,4}:){1,6}:([0-9a-f]{1,4}(:[0-9a-f]{1,4}){0,5})?(?![\\w:])"),
            Regex("(?<![\\w.])((25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1?\\d?\\d)(?![\\w.])"),
            Regex("(?i)\\b[0-9a-f]{16,}\\b"),
        )
    }
}
