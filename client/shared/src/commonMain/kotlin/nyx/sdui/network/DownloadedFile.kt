package nyx.sdui.network

/** A file the server returned for a download action. */
class DownloadedFile(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
)
