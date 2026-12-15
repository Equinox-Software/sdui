package sdui_frontend.i18n

import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import java.util.Locale
import java.util.Properties

/** Display languages supported by the example pages. */
enum class Language(val code: String, val locale: Locale) {
    EN("en", Locale.ENGLISH),
    DE("de", Locale.GERMAN),
    ;

    companion object {
        fun fromTag(tag: String): Language = when (tag.substringBefore('-').lowercase()) {
            "de" -> DE
            else -> EN
        }
    }
}

/** Message bundle loaded from `messages_<language>.properties` (UTF-8). */
class Messages private constructor(private val properties: Properties) {

    operator fun get(key: String): String = properties.getProperty(key, key)

    fun format(key: String, vararg args: Any): String =
        java.text.MessageFormat.format(properties.getProperty(key, key), *args)

    companion object {
        // The bundles never change at runtime: load each language once instead of
        // re-reading and re-parsing the properties file on every page request.
        private val bundles = java.util.concurrent.ConcurrentHashMap<Language, Messages>()

        fun forLanguage(language: Language): Messages = bundles.computeIfAbsent(language) { load(it) }

        private fun load(language: Language): Messages {
            val properties = Properties()
            val resource = "messages_${language.code}.properties"
            val stream = Messages::class.java.classLoader.getResourceAsStream(resource)
                ?: error("Missing message file $resource")
            stream.reader(Charsets.UTF_8).use { properties.load(it) }
            return Messages(properties)
        }
    }
}

/** Picks the best supported language from the Accept-Language header (English fallback). */
fun ApplicationCall.language(): Language {
    val header = request.header(HttpHeaders.AcceptLanguage) ?: return Language.EN
    return header.split(',')
        .map { it.substringBefore(';').trim() }
        .firstOrNull { it.isNotBlank() }
        ?.let(Language::fromTag)
        ?: Language.EN
}
