package nyx.sdui.schema

import io.github.optimumcode.json.schema.JsonSchema
import io.github.optimumcode.json.schema.SchemaType
import io.github.optimumcode.json.schema.ValidationError
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Validates SDUI server JSON against the embedded copies of the repository's
 * JSON Schema files (`schema/sdui-page.schema.json` and
 * `schema/sdui-theme.schema.json`), generated into [SduiSchemas] at build time.
 *
 * This runs on every platform (JVM, Android, iOS, wasmJs) before the client
 * decodes a page or applies a theme, so a server that breaks the wire contract
 * fails with a clear error instead of a half-rendered screen.
 */
object SduiSchemaValidator {

    private val json = Json

    private val pageSchema: JsonSchema by lazy {
        JsonSchema.fromDefinition(SduiSchemas.page, SchemaType.DRAFT_2020_12)
    }

    private val themeSchema: JsonSchema by lazy {
        JsonSchema.fromDefinition(SduiSchemas.theme, SchemaType.DRAFT_2020_12)
    }

    /** Reasons why [text] is not a valid SDUI page; empty when it is. */
    fun pageErrors(text: String): List<String> = errors(pageSchema, text)

    /** Reasons why [text] is not a valid SDUI theme; empty when it is. */
    fun themeErrors(text: String): List<String> = errors(themeSchema, text)

    /** Validates an already parsed page element (the repository parses once). */
    fun validatePage(element: JsonElement): List<String> = errors(pageSchema, element)

    /** Validates an already parsed theme element. */
    fun validateTheme(element: JsonElement): List<String> = errors(themeSchema, element)

    private fun errors(schema: JsonSchema, text: String): List<String> {
        val element: JsonElement = try {
            json.parseToJsonElement(text)
        } catch (error: Throwable) {
            return listOf("not valid JSON: ${error.message ?: "parse error"}")
        }
        return errors(schema, element)
    }

    private fun errors(schema: JsonSchema, element: JsonElement): List<String> {
        val collected = mutableListOf<ValidationError>()
        schema.validate(element, collected::add)
        return collected.map { "${it.objectPath} ${it.message}" }.distinct().sorted()
    }
}
