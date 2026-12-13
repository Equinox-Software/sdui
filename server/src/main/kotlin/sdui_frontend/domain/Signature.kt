package sdui_frontend.domain

import kotlinx.serialization.Serializable

@Serializable
data class SignaturePoint(val x: Float, val y: Float)

/** Signature captured on the client as normalized vector strokes (0..1 coordinates). */
@Serializable
data class SignatureData(
    val width: Int,
    val height: Int,
    val strokes: List<List<SignaturePoint>>,
) {
    val isEmpty: Boolean get() = strokes.all { it.size < 2 }

    companion object {
        const val MAX_STROKES = 200
        const val MAX_POINTS = 20_000

        /** Parses and validates the JSON sent by the client; null when it is unusable. */
        fun parseOrNull(json: String?): SignatureData? {
            if (json.isNullOrBlank()) return null
            val data = runCatching { kotlinx.serialization.json.Json.decodeFromString<SignatureData>(json) }.getOrNull()
                ?: return null
            if (data.width <= 0 || data.height <= 0) return null
            if (data.strokes.size > MAX_STROKES) return null
            if (data.strokes.sumOf { it.size } > MAX_POINTS) return null
            if (data.strokes.any { stroke -> stroke.any { it.x !in 0f..1f || it.y !in 0f..1f } }) return null
            return data
        }
    }
}
