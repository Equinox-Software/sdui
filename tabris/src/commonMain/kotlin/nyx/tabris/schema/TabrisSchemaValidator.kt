package nyx.tabris.schema

import io.github.optimumcode.json.schema.JsonSchema
import io.github.optimumcode.json.schema.SchemaType
import io.github.optimumcode.json.schema.ValidationError
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Draft 2020-12 validator for the Tabris/SWT backend UI schema, compiled into
 * the shared client module so Android (and desktop/iOS/web) validate Tabris UI
 * JSON against the exact schema the server uses.
 */
object TabrisSchemaValidator {
    const val file = "tabris-ui.schema.json"
    const val draft = "https://json-schema.org/draft/2020-12/schema"

    val schemaText: String get() = TabrisSchemas.ui

    private val json = Json

    private val schema: JsonSchema by lazy {
        JsonSchema.fromDefinition(TabrisSchemas.ui, SchemaType.DRAFT_2020_12)
    }

    /** Reasons why [text] is not a valid Tabris UI definition; empty when it is. */
    fun uiErrors(text: String): List<String> {
        val element: JsonElement = try {
            json.parseToJsonElement(text)
        } catch (error: Throwable) {
            return listOf("not valid JSON: ${error.message ?: "parse error"}")
        }
        return uiErrors(element)
    }

    /** Validates an already parsed Tabris UI element. */
    fun uiErrors(element: JsonElement): List<String> = errors(schema, element)

    fun validateUi(element: JsonElement): List<String> = uiErrors(element)

    /** Fails with the schema file and every violation when [text] does not match. */
    fun requireValid(text: String): String {
        val errors = uiErrors(text)
        check(errors.isEmpty()) { "JSON does not match tabris/schema/$file: ${errors.joinToString("; ")}" }
        return text
    }

    private fun errors(schema: JsonSchema, element: JsonElement): List<String> {
        val collected = mutableListOf<ValidationError>()
        schema.validate(element, collected::add)
        return collected.map { "${it.objectPath} ${it.message}" }.distinct().sorted()
    }
}
