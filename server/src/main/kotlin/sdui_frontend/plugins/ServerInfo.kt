package sdui_frontend.plugins

import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Properties

/** What the root page may tell the user about the running server - nothing that helps an attacker. */
data class ServerInfo(
    val serverVersion: String,
    val apiVersion: Int,
    val startedAt: String,
    val uptime: String,
    val builtAt: String,
    val demoData: Boolean,
)

object BuildInfo {
    private val properties: Properties by lazy {
        Properties().apply {
            BuildInfo::class.java.classLoader.getResourceAsStream("build-info.properties")?.use(::load)
        }
    }

    /** Timestamp (UTC) the distribution was built, i.e. when it was deployed. */
    val builtAt: String
        get() = properties.getProperty("builtAt", "unknown")
}

/** Tracks how long this server process has been up. */
class ServerRuntime(private val startedAt: Instant = Instant.now()) {

    private val formatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC)

    fun startedAtText(): String = formatter.format(startedAt)

    fun uptimeText(now: Instant = Instant.now()): String {
        val duration = Duration.between(startedAt, now)
        return when {
            duration.toDays() > 0 -> "${duration.toDays()}d ${duration.toHoursPart()}h ${duration.toMinutesPart()}m"
            duration.toHours() > 0 -> "${duration.toHours()}h ${duration.toMinutesPart()}m"
            else -> "${duration.toMinutes()}m ${duration.seconds % 60}s"
        }
    }

    fun info(demoData: Boolean) = ServerInfo(
        serverVersion = SduiVersion.SERVER,
        apiVersion = SduiVersion.API,
        startedAt = startedAtText(),
        uptime = uptimeText(),
        builtAt = BuildInfo.builtAt,
        demoData = demoData,
    )
}
