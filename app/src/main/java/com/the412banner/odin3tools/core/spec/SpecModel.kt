package com.the412banner.odin3tools.core.spec

enum class Mark { NONE, GOOD, BAD, WARN }

/** One line of the sheet. [value] null = not readable; [rootOnly] = readable with root. */
data class SpecRow(val key: String, val value: String?, val mark: Mark = Mark.NONE, val rootOnly: Boolean = false)

data class SpecSection(val title: String, val rows: List<SpecRow>)

enum class FactKind { CHIP, CPU, GPU, RAM, STORAGE, DISPLAY, BATTERY, ANDROID, NPU, ROOT }

data class SpecFact(val kind: FactKind, val label: String, val value: String, val detail: String? = null, val mark: Mark = Mark.NONE)

/** Temperature limits (°C) of one kind of sensor, from the kernel thermal zones. */
data class ThermalPart(val part: String, val sensors: Int, val slows: List<Int>, val hot: List<Int>, val critical: List<Int>)

data class ThermalLevel(val name: String, val celsius: Float)

data class ThermalInfo(
    val zones: Int = 0,
    val limits: Int = 0,
    val parts: List<ThermalPart> = emptyList(),
    /** Android's skin (case) levels from the thermal HAL, root only. */
    val skin: List<ThermalLevel> = emptyList(),
    /** Other HAL limits, e.g. "Battery" to "Severe 80 · Shutdown 90". */
    val hal: List<Pair<String, String>> = emptyList(),
    val now: String? = null,
    val status: String? = null,
)

data class SpecSheet(
    val title: String,
    val model: String,
    val time: Long,
    val rooted: Boolean,
    val rootLabel: String,
    val pills: List<String>,
    val facts: List<SpecFact>,
    val sections: List<SpecSection>,
    val thermal: ThermalInfo,
) {
    val unknown get() = sections.sumOf { s -> s.rows.count { it.value == null } }

    fun shown(r: SpecRow): String = r.value ?: if (!rooted && r.rootOnly) "needs root" else "unknown"
}
