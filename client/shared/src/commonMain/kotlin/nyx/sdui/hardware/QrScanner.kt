package nyx.sdui.hardware

/**
 * Scans a QR code and returns its raw content, or null when the user cancels.
 * Implemented on platforms that have a camera-based scanner.
 */
fun interface QrScanner {
    suspend fun scan(): String?
}
