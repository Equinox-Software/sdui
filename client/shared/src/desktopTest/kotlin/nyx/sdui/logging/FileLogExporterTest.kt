package nyx.sdui.logging

import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileLogExporterTest {

    @Test
    fun `export writes the log content into the directory`() = runTest {
        val directory = Files.createTempDirectory("sdui-logs").toString()
        val exporter = FileLogExporter(directory, FileSystem.SYSTEM)

        val message = exporter.export("first line\nsecond line")

        val file = "$directory/sdui-logs.txt".toPath()
        assertEquals("first line\nsecond line", FileSystem.SYSTEM.read(file) { readUtf8() })
        assertTrue(message.endsWith("sdui-logs.txt"), message)
    }

    @Test
    fun `export creates missing directories and honours a custom file name`() = runTest {
        val root = Files.createTempDirectory("sdui-logs").toString()
        val directory = "$root/nested/deeper"
        val exporter = FileLogExporter(directory, FileSystem.SYSTEM, fileName = "export.txt")

        exporter.export("content")

        val file: Path = "$directory/export.txt".toPath()
        assertTrue(FileSystem.SYSTEM.exists(file))
        assertEquals("content", FileSystem.SYSTEM.read(file) { readUtf8() })
    }
}
