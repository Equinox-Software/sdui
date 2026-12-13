package nyx.sdui.network

/** Saves a downloaded file where the user can find it, returning a status message. */
fun interface FileSaver {
    suspend fun save(fileName: String, mimeType: String, bytes: ByteArray): String
}
