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
        fun fromTag(tag: String): Language {
            val end = tag.indexOf('-').let { if (it < 0) tag.length else it }
            if (end == 2 && (tag[0] == 'd' || tag[0] == 'D') && (tag[1] == 'e' || tag[1] == 'E')) return DE
            return when (tag.substringBefore('-').lowercase()) {
                "de" -> DE
                else -> EN
            }
        }
    }
}

/** Message bundle loaded from `messages_<language>.properties` (UTF-8). */
class Messages private constructor(private val strings: Map<String, String>) {

    operator fun get(key: String): String = strings[key] ?: key

    fun format(key: String, vararg args: Any): String {
        val pattern = strings[key] ?: key
        // Plain {n} placeholders are the common case and are formatted much
        // faster than MessageFormat; anything fancier falls back to it.
        return fastFormatMessage(pattern, args) ?: java.text.MessageFormat.format(pattern, *args)
    }

    companion object {
        // The bundles never change at runtime: load each language once instead of
        // re-reading and re-parsing the properties file on every page request.
        // Lookups read an immutable map; there is no monitor on the request path.
        private val en: Messages by lazy { load(Language.EN) }
        private val de: Messages by lazy { load(Language.DE) }

        fun forLanguage(language: Language): Messages = when (language) {
            Language.EN -> en
            Language.DE -> de
        }

        private fun load(language: Language): Messages {
            val properties = Properties()
            val resource = "messages_${language.code}.properties"
            val stream = Messages::class.java.classLoader.getResourceAsStream(resource)
                ?: error("Missing message file $resource")
            stream.reader(Charsets.UTF_8).use { properties.load(it) }
            val strings = HashMap<String, String>(properties.size * 2)
            for (name in properties.stringPropertyNames()) {
                strings[name] = properties.getProperty(name)
            }
            return Messages(strings)
        }
    }
}

/**
 * Equivalent to [java.text.MessageFormat.format] for patterns that only use
 * plain `{n}` placeholders - which is what all bundled messages do.
 *
 * Returns null when MessageFormat could behave differently, so the caller
 * falls back to it: single quotes (MessageFormat's quoting), `{n,type}`
 * formats, unbalanced braces, a missing argument, or a date argument.
 * Numbers are formatted exactly like MessageFormat does (default locale).
 */
private val numberFormat = ThreadLocal.withInitial { java.text.NumberFormat.getInstance() }

internal fun fastFormatMessage(pattern: String, args: Array<out Any>): String? {
    if ('\'' in pattern) return null
    val out = StringBuilder(pattern.length + 16)
    var i = 0
    while (i < pattern.length) {
        val c = pattern[i]
        when (c) {
            '{' -> {
                val end = pattern.indexOf('}', i + 1)
                if (end < 0) return null
                val index = pattern.substring(i + 1, end).trim().toIntOrNull() ?: return null
                val arg = args.getOrNull(index) ?: return null
                when (arg) {
                    is Number -> out.append(numberFormat.get().format(arg))
                    is java.util.Date -> return null
                    else -> out.append(arg)
                }
                i = end + 1
            }

            '}' -> return null
            else -> {
                out.append(c)
                i++
            }
        }
    }
    return out.toString()
}

/** Picks the best supported language from the Accept-Language header (English fallback). */
fun ApplicationCall.language(): Language =
    languageForAcceptLanguage(request.header(HttpHeaders.AcceptLanguage))

internal fun languageForAcceptLanguage(header: String?): Language {
    if (header == null) return Language.EN
    // Same selection as splitting on ',', taking the first non-blank tag before
    // ';' - done with index scans so a normal request allocates just the tag.
    var start = 0
    while (start < header.length) {
        val comma = header.indexOf(',', start)
        val segmentEnd = if (comma < 0) header.length else comma
        var tagStart = start
        var tagEnd = segmentEnd
        while (tagStart < tagEnd && header[tagStart].isWhitespace()) tagStart++
        val semicolon = header.indexOf(';', tagStart)
        if (semicolon in tagStart until tagEnd) tagEnd = semicolon
        while (tagEnd > tagStart && header[tagEnd - 1].isWhitespace()) tagEnd--
        if (tagStart < tagEnd) return Language.fromTag(header.substring(tagStart, tagEnd))
        if (comma < 0) break
        start = comma + 1
    }
    return Language.EN
}
