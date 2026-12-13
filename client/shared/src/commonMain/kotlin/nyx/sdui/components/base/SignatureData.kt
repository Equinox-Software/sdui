package nyx.sdui.components.base

import kotlinx.serialization.Serializable

@Serializable
data class SignaturePoint(val x: Float, val y: Float)

/** Signature sent to the server as normalized vector strokes (0..1 coordinates). */
@Serializable
data class SignatureData(
    val width: Int,
    val height: Int,
    val strokes: List<List<SignaturePoint>>,
)
