package nyx.sdui.network

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Saves downloads to the public Downloads collection (or app storage on old Android). */
class AndroidFileSaver(private val context: Context) : FileSaver {

    override suspend fun save(fileName: String, mimeType: String, bytes: ByteArray): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create the download")
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("Could not write the download")
            return "Saved $fileName to Downloads"
        }
        val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
        val file = File(directory, fileName).apply { writeBytes(bytes) }
        return "Saved to ${file.absolutePath}"
    }
}
