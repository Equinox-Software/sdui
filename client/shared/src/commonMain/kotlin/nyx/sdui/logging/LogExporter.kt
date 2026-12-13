package nyx.sdui.logging

/** Writes the exported log text somewhere the user can reach and returns a status message. */
fun interface LogExporter {
    suspend fun export(content: String): String
}
