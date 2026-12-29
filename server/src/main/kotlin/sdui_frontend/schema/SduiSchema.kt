package sdui_frontend.schema

import com.networknt.schema.InputFormat
import com.networknt.schema.JsonSchema
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SpecVersion
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * The JSON Schema documents of the SDUI wire contract, stored in `/schema` at
 * the repository root and bundled into the server's resources under the same
 * name. Every schema is self-contained (Draft 2020-12) so the server, the
 * backend tests and the Kotlin client can validate without network access.
 */
enum class SduiSchemaDocument(val file: String) {
    PAGE("sdui-page.schema.json"),
    THEME("sdui-theme.schema.json"),
    ERROR("sdui-error.schema.json"),
    LOGIN("sdui-login.schema.json"),
    ROUTE_TOKEN("sdui-route-token.schema.json"),
    TOKEN("sdui-token.schema.json"),
    HEALTH("sdui-health.schema.json"),
    VERSION("sdui-version.schema.json"),
    VERSION_MISMATCH("sdui-version-mismatch.schema.json"),
    USER_PROFILE("sdui-user-profile.schema.json"),
    NOTIFICATION("sdui-notification.schema.json"),
    WAREHOUSE_EVENT("sdui-warehouse-event.schema.json"),
    ;

    /** The schema text exactly as served at GET /schema/<file>. */
    val text: String by lazy {
        val stream = resource() ?: error("schema resource schema/$file is missing from the classpath")
        stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    fun resource(): InputStream? = SduiSchemaDocument::class.java.classLoader.getResourceAsStream("schema/$file")

    /**
     * Valid page JSON strings whose schema check already passed. Dynamic pages
     * repeat a lot across users and refreshes; a bounded cache keeps the hot
     * path at a string lookup instead of a full schema walk. Invalid JSON is
     * never cached.
     */
    private val validPages = ConcurrentHashMap<String, Boolean>()

    /** Validation messages for [json]; empty when it matches the schema. */
    fun validate(json: String): List<String> = validator.validate(json)

    /** Validation messages for [element]; empty when it matches the schema. */
    fun validate(element: kotlinx.serialization.json.JsonElement): List<String> = validate(element.toString())

    /**
     * Like [validate], but remembers valid page JSON so repeated dynamic pages
     * skip the schema walk. Only the page schema is cached: theme and API
     * payloads are cold paths.
     */
    fun validateCached(json: String): List<String> {
        if (this == PAGE && validPages.containsKey(json)) return emptyList()
        val errors = validate(json)
        if (errors.isEmpty() && this == PAGE) rememberValid(json)
        return errors
    }

    private fun rememberValid(json: String) {
        if (validPages.size >= MAX_VALIDATED_PAGES) validPages.clear()
        validPages.putIfAbsent(json, true)
    }

    /** Fails with the schema file and every violation when [json] does not match. */
    fun requireValid(json: String): String {
        val errors = validateCached(json)
        check(errors.isEmpty()) { "JSON does not match schema/$file: ${errors.joinToString("; ")}" }
        return json
    }

    internal fun clearValidationCacheForTests() = validPages.clear()
    internal fun validationCacheSizeForTests(): Int = validPages.size

    private val validator: SchemaValidator by lazy { SchemaValidator(this) }

    companion object {
        /** Entries kept in the validated-page cache (roughly 4 MB at 30 KB/page). */
        const val MAX_VALIDATED_PAGES = 128

        fun fromFile(name: String): SduiSchemaDocument? = entries.firstOrNull { it.file == name }
    }
}

/** Draft 2020-12 validator for one [SduiSchemaDocument]. */
class SchemaValidator(private val document: SduiSchemaDocument) {
    private val schema: JsonSchema =
        JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
            .getSchema(document.text)

    /**
     * Validates a JSON string. Malformed JSON is reported as one error instead
     * of throwing, so callers can show a single, readable failure message.
     */
    fun validate(json: String): List<String> = try {
        schema.validate(json, InputFormat.JSON)
            .map { it.message }
            .distinct()
            .sorted()
    } catch (error: Exception) {
        listOf("invalid JSON: ${error.message ?: error::class.simpleName}")
    }

    fun validate(element: kotlinx.serialization.json.JsonElement): List<String> = validate(element.toString())
}
