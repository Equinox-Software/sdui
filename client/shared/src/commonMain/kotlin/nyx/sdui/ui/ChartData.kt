package nyx.sdui.ui

/** Chart shapes the CHART component can draw. */
internal enum class ChartType {
    BAR,
    LINE,
    AREA,
    PIE,
    ;

    companion object {
        /** The type travels in the component's label; anything unknown stays a bar chart. */
        fun fromLabel(label: String?): ChartType =
            entries.firstOrNull { it.name.equals(label, ignoreCase = true) } ?: BAR
    }
}

internal data class ChartEntry(val label: String, val value: Float)

/** Parsed CHART payload: the wire data is "label=value;label=value". */
internal data class ChartData(val type: ChartType, val entries: List<ChartEntry>) {

    val maxValue: Float get() = entries.maxOfOrNull { it.value }?.takeIf { it > 0f } ?: 1f

    /** Share of the total, for pie slices. */
    fun fraction(entry: ChartEntry): Float {
        val total = entries.sumOf { it.value.toDouble() }.toFloat()
        return if (total > 0f) entry.value / total else 0f
    }

    companion object {
        fun parse(raw: String, typeLabel: String? = null): ChartData? {
            val entries = raw.split(";").mapNotNull { entry ->
                val parts = entry.split("=", limit = 2)
                val value = parts.getOrNull(1)?.toFloatOrNull() ?: return@mapNotNull null
                ChartEntry(parts[0], value)
            }
            if (entries.isEmpty()) return null
            return ChartData(ChartType.fromLabel(typeLabel), entries)
        }
    }
}
