package com.mockroute.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * English → Spanish for everything the app says. The English text is the key in the dictionary ([SPANISH]); a key may have
 * %s for the parts that change ("%s left"), and then also matches a finished text ("5 min left"). A text made of parts
 * joined with " · " or written on several lines is translated part by part. What isn't in the dictionary (names, numbers) stays as it is.
 * Notification channel, tile and shortcut texts use Android string resources (values-es).
 */
object I18n {
    var spanish by mutableStateOf(false)
        private set

    /** [language]: "system", "en" or "es". */
    fun apply(language: String) {
        spanish = when (language) {
            "es" -> true
            "en" -> false
            else -> Locale.getDefault().language == "es"
        }
    }

    fun tr(en: String): String {
        if (!spanish || en.isEmpty()) return en
        SPANISH[en]?.let { return it }
        cache[en]?.let { return it }
        return translate(en).also { cache.put(en, it) }
    }

    /** [template] with its %s filled in, in the app's language. */
    fun f(template: String, vararg args: Any?): String = fill(tr(template), args.map { it.toString() })

    private fun fill(template: String, args: List<String>): String {
        val parts = template.split("%s")
        return buildString { parts.forEachIndexed { i, p -> append(p); if (i < parts.lastIndex) append(args.getOrElse(i) { "" }) } }
    }

    private val cache = android.util.LruCache<String, String>(400)

    /** The dictionary's texts with changing parts, the most specific ones first. */
    private val templates by lazy {
        SPANISH.keys.filter { "%s" in it }.sortedByDescending { it.replace("%s", "").length }
            .map { Regex(it.split("%s").joinToString("(.+?)", "^", "$") { p -> Regex.escape(p) }) to SPANISH.getValue(it) }
    }

    private fun translate(en: String): String {
        if ("\n" in en) return en.split("\n").joinToString("\n", transform = ::tr)
        for ((pattern, es) in templates) {
            val m = pattern.matchEntire(en) ?: continue
            return fill(es, m.groupValues.drop(1).map(::tr))
        }
        return if (" · " in en) en.split(" · ").joinToString(" · ", transform = ::tr) else en
    }
}
