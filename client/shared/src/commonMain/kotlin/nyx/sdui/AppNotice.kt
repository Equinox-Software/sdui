package nyx.sdui

/**
 * A problem the user should actually read, shown in a small dialog instead of
 * a passing toast.
 *
 * [requestId] is the server's `X-Request-Id` when the failure came from a
 * request; [sessionId] identifies this app run for problems that never reached
 * the server (permissions, hardware, crashes). Either way support can match
 * the dialog against a log line.
 */
data class AppNotice(
    val message: String,
    val requestId: String? = null,
    val sessionId: String? = null,
) {
    /** The id line shown under the message, if there is one. */
    val reference: String?
        get() = requestId?.let { "Request ID: $it" }
            ?: sessionId?.let { "Session ID: $it" }
}
