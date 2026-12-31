package nyx.tabris.schema

import com.networknt.schema.InputFormat
import com.networknt.schema.JsonSchema
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SpecVersion
import kotlinx.serialization.json.JsonElement

/**
 * Draft 2020-12 validator for the Tabris/SWT backend UI schema on the JVM
 * server. The schema lives in `tabris/schema/tabris-ui.schema.json` and is
 * bundled at `schema/tabris-ui.schema.json`; the Android client validates the
 * same document with the shared Kotlin implementation of the same API.
 */
object TabrisSchemaValidator {
    const val file = "tabris-ui.schema.json"
    const val draft = "https://json-schema.org/draft/2020-12/schema"

    val schemaText: String by lazy {
        val stream = TabrisSchemaValidator::class.java.classLoader.getResourceAsStream("schema/$file")
            ?: error("schema resource schema/$file is missing from the classpath")
        stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private val schema: JsonSchema by lazy {
        JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(schemaText)
    }

    /** Validation messages for [json]; empty when it matches the Tabris UI schema. */
    fun uiErrors(json: String): List<String> = try {
        schema.validate(json, InputFormat.JSON)
            .map { it.message }
            .distinct()
            .sorted()
    } catch (error: Exception) {
        listOf("invalid JSON: ${error.message ?: error::class.simpleName}")
    }

    /** Validates an already parsed Tabris UI element. */
    fun validateUi(element: JsonElement): List<String> = uiErrors(element.toString())

    /** Fails with the schema file and every violation when [json] does not match. */
    fun requireValid(json: String): String {
        val errors = uiErrors(json)
        check(errors.isEmpty()) { "JSON does not match tabris/schema/$file: ${errors.joinToString("; ")}" }
        return json
    }
}
