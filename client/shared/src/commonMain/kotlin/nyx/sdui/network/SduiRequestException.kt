package nyx.sdui.network

/**
 * A failed request to the server. [requestId] is the server's X-Request-Id for the
 * request - shown to the user so support can find the matching server log line.
 */
class SduiRequestException(
    message: String,
    val requestId: String? = null,
    val statusCode: Int? = null,
) : Exception(message)
