package nyx.sdui.network

import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

/** Saves downloads into the app's Documents directory. */
class IosFileSaver(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : FileSaver {

    override suspend fun save(fileName: String, mimeType: String, bytes: ByteArray): String {
        val documents = NSFileManager.defaultManager
            .URLsForDirectory(NSDocumentDirectory, NSUserDomainMask)
            .firstOrNull()
            ?.toString()
            ?: error("No documents directory")
        val path = "$documents/$fileName".toPath()
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) { write(bytes) }
        return "Saved to $path"
    }
}
