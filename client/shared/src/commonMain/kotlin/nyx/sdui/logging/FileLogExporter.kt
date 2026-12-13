package nyx.sdui.logging

import okio.FileSystem
import okio.Path.Companion.toPath

/** Writes the log export to a file inside [directory]. */
class FileLogExporter(
    private val directory: String,
    private val fileSystem: FileSystem,
    private val fileName: String = "sdui-logs.txt",
) : LogExporter {

    override suspend fun export(content: String): String {
        val path = "$directory/$fileName".toPath()
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) {
            writeUtf8(content)
        }
        return "Logs saved to $path"
    }
}

/** Percent-encodes text as UTF-8, e.g. for data URLs. */
fun percentEncode(text: String): String = buildString {
    text.encodeToByteArray().forEach { byte ->
        val value = byte.toInt() and 0xFF
        val char = value.toChar()
        if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "-_.!~*'()") {
            append(char)
        } else {
            append('%').append(value.toString(16).uppercase().padStart(2, '0'))
        }
    }
}
