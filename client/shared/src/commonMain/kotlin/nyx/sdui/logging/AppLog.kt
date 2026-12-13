package nyx.sdui.logging

import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * In-memory ring buffer of app log lines. Backed by a shared flow's replay cache,
 * which is thread-safe and keeps the most recent entries.
 */
object AppLog {

    private const val CAPACITY = 500

    private val lines = MutableSharedFlow<String>(replay = CAPACITY, extraBufferCapacity = 64)

    fun log(message: String) {
        lines.tryEmit(message)
    }

    fun snapshot(): List<String> = lines.replayCache

    fun asText(): String = snapshot().joinToString("\n")
}
