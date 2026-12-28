package sdui_frontend.schema

import com.networknt.schema.InputFormat
import com.networknt.schema.JsonSchema
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SpecVersion
import java.io.InputStream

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

    /** Validation messages for [json]; empty when it matches the schema. */
    fun validate(json: String): List<String> = validator.validate(json)

    /** Validation messages for [element]; empty when it matches the schema. */
    fun validate(element: kotlinx.serialization.json.JsonElement): List<String> = validate(element.toString())

    /** Fails with the schema file and every violation when [json] does not match. */
    fun requireValid(json: String): String {
        val errors = validate(json)
        check(errors.isEmpty()) { "JSON does not match schema/$file: ${errors.joinToString("; ")}" }
        return json
    }

    private val validator: SchemaValidator by lazy { SchemaValidator(this) }

    companion object {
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
