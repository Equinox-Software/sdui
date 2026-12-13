package nyx.sdui.network

import okio.FileSystem
import okio.Path.Companion.toPath
import java.io.File

/** Saves downloads to ~/Downloads (falling back to the home directory). */
class DesktopFileSaver(
    private val directory: String = defaultDirectory(),
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : FileSaver {

    override suspend fun save(fileName: String, mimeType: String, bytes: ByteArray): String {
        val path = "$directory/$fileName".toPath()
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) { write(bytes) }
        return "Saved to $path"
    }

    companion object {
        fun defaultDirectory(): String {
            val home = System.getProperty("user.home")
            val downloads = File(home, "Downloads")
            return (if (downloads.isDirectory) downloads else File(home)).absolutePath
        }
    }
}
