package com.mockroute.core.geo

/** A place somebody typed, pasted or shared: a position, a name, or both. */
data class SharedPlace(val point: LatLon?, val name: String?)

/**
 * Reads positions from text: "40.4168, -3.7038", "40,4168; -3,7038", "40.4168° N 3.7038° W", 40°25'00.5"N 3°42'14"W,
 * `geo:` links and the usual map links (Google, Apple, OpenStreetMap). No network: a shortened link has no position in it.
 */
object PlaceParser {
    private const val NUM = """[-+]?\d{1,3}(?:[.]\d+)?"""

    fun parse(text: String): LatLon? {
        val t = decode(text.trim())
        if (t.startsWith("geo:", ignoreCase = true)) return parseGeo(t).point
        return link(t) ?: degrees(t) ?: hemispheres(t) ?: decimals(t)
    }

    /** `geo:lat,lon?q=lat,lon(Name)`, `geo:0,0?q=Some address`. */
    fun parseGeo(uri: String): SharedPlace {
        val t = decode(uri.trim()).removePrefix("geo:").removePrefix("GEO:")
        val q = Regex("""[?&]q=([^&]*)""").find(t)?.groupValues?.get(1)?.trim().orEmpty()
        val label = Regex("""\(([^)]*)\)\s*$""").find(q)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
        val inQuery = decimals(q.substringBefore('('))
        val main = pair(Regex("""^\s*($NUM)\s*,\s*($NUM)""").find(t)).takeIf { it != LatLon(0.0, 0.0) || q.isEmpty() }
        val point = inQuery ?: main
        return SharedPlace(point, label ?: q.takeIf { inQuery == null && it.isNotEmpty() && point == null })
    }

    /** Text shared by another app: its position, or else what to search for (without the links). */
    fun parseShared(text: String): SharedPlace {
        if (text.trim().startsWith("geo:", ignoreCase = true)) return parseGeo(text)
        val words = text.replace(Regex("""https?://\S+"""), " ").replace(Regex("""\s+"""), " ").trim()
        // A lone "12, 34" inside a sentence is no position; the whole text or a map link is.
        val point = Regex("""https?://\S+""").findAll(text).firstNotNullOfOrNull { link(decode(it.value)) } ?: parse(words)
        return SharedPlace(point, words.takeIf { it.isNotEmpty() && (point == null || parse(it) == null) })
    }

    private fun link(t: String): LatLon? {
        if (!t.contains("://")) return null
        // Google: the pin (!3d…!4d…) is exact, "@lat,lon" is only the middle of the screen.
        pair(Regex("""!3d($NUM)!4d($NUM)""").find(t))?.let { return it }
        pair(Regex("""[?&](?:q|query|ll|sll|daddr|destination|center|coordinate)=(?:loc:)?\s*($NUM)\s*,\s*($NUM)""").find(t))?.let { return it }
        val mlat = Regex("""[?&]mlat=($NUM)""").find(t)?.groupValues?.get(1)?.toDoubleOrNull()
        val mlon = Regex("""[?&]mlon=($NUM)""").find(t)?.groupValues?.get(1)?.toDoubleOrNull()
        if (mlat != null && mlon != null) return valid(mlat, mlon)
        pair(Regex("""/@($NUM),($NUM)""").find(t))?.let { return it }
        pair(Regex("""/(?:search|place|dir)/\s*($NUM),\s*($NUM)""").find(t))?.let { return it }
        return pair(Regex("""#map=[\d.]+/($NUM)/($NUM)""").find(t))
    }

    private fun decimals(t: String): LatLon? {
        val s = t.trim().removeSurrounding("(", ")").trim()
        pair(Regex("""^($NUM)\s*°?\s*[,;\s]\s*($NUM)\s*°?$""").find(s))?.let { return it }
        // Decimal commas: "40,4168; -3,7038" or "40,4168 -3,7038".
        val c = Regex("""^([-+]?\d{1,3},\d+)\s*[;\s,]\s*([-+]?\d{1,3},\d+)$""").find(s) ?: return null
        return valid(c.groupValues[1].replace(',', '.').toDouble(), c.groupValues[2].replace(',', '.').toDouble())
    }

    /** 40.4168° N, 3.7038° W (O = oeste). */
    private fun hemispheres(t: String): LatLon? {
        val m = Regex("""^(\d{1,3}(?:[.,]\d+)?)\s*°?\s*([NS])[\s,;]+(\d{1,3}(?:[.,]\d+)?)\s*°?\s*([EWO])$""", RegexOption.IGNORE_CASE).find(t) ?: return null
        val (a, ns, b, ew) = m.destructured
        return signed(a.replace(',', '.').toDouble(), ns, b.replace(',', '.').toDouble(), ew)
    }

    /** 40°25'00.5"N 3°42'14"W. */
    private fun degrees(t: String): LatLon? {
        val part = """(\d{1,3})\s*°\s*(\d{1,2})\s*['′’]\s*(?:(\d{1,2}(?:[.,]\d+)?)\s*["″”]?\s*)?"""
        val m = Regex("^$part([NS])[\\s,;]*$part([EWO])$", RegexOption.IGNORE_CASE).find(t) ?: return null
        val g = m.groupValues
        fun dec(i: Int) = g[i].toDouble() + g[i + 1].toDouble() / 60 + (g[i + 2].replace(',', '.').toDoubleOrNull() ?: 0.0) / 3600
        return signed(dec(1), g[4], dec(5), g[8])
    }

    private fun signed(lat: Double, ns: String, lon: Double, ew: String) =
        valid(if (ns.equals("S", true)) -lat else lat, if (ew.equals("E", true)) lon else -lon)

    private fun pair(m: MatchResult?): LatLon? = m?.let { valid(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()) }

    private fun valid(lat: Double, lon: Double): LatLon? = if (lat in -90.0..90.0 && lon in -180.0..180.0) LatLon(lat, lon) else null

    private fun decode(t: String): String =
        if ('%' !in t && !(t.contains("://") || t.startsWith("geo:", true))) t
        else runCatching { java.net.URLDecoder.decode(t.replace("+", if (Regex("""[=,]\+\d""").containsMatchIn(t)) "%2B" else "+"), "UTF-8") }.getOrDefault(t)
}
