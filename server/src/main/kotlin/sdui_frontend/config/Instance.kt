package sdui_frontend.config

/**
 * Identity of this server process. Several instances can run behind one load
 * balancer; the id shows up in logs, the /health answer and the X-SDUI-Instance
 * response header, so a request can be traced to the instance that served it.
 *
 * Configured with INSTANCE_ID (container name, pod name...); falls back to the
 * host name and finally to a fixed local label.
 */
object Instance {
    val id: String = System.getenv("INSTANCE_ID")?.takeIf { it.isNotBlank() }
        ?: System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
        ?: "sdui-local"
}
