package com.mockroute.core.geo

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A place with a name: saved by the user, searched recently, or found. */
@Serializable
data class SavedPlace(val name: String, val lat: Double, val lon: Double, /** Street, city… of a search result. */ val detail: String = "") {
    val point: LatLon get() = LatLon(lat, lon)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val list = kotlinx.serialization.builtins.ListSerializer(serializer())

        fun encode(places: List<SavedPlace>): String = json.encodeToString(list, places)

        fun decode(text: String?): List<SavedPlace> =
            if (text == null) emptyList() else runCatching { json.decodeFromString(list, text) }.getOrDefault(emptyList())

        /** The places in an answer of Photon (https://photon.komoot.io, OpenStreetMap data, no key). */
        fun fromPhoton(body: String): List<SavedPlace> = runCatching {
            json.parseToJsonElement(body).jsonObject["features"]!!.jsonArray.mapNotNull { f ->
                val c = f.jsonObject["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: return@mapNotNull null
                val p = f.jsonObject["properties"]?.jsonObject ?: return@mapNotNull null
                fun s(key: String) = p[key]?.jsonPrimitive?.contentOrNull?.trim()?.ifEmpty { null }
                val street = listOfNotNull(s("street"), s("housenumber")).joinToString(" ").ifEmpty { null }
                val name = s("name") ?: street ?: s("city") ?: return@mapNotNull null
                val detail = listOfNotNull(street, s("postcode"), s("city"), s("state"), s("country")).distinct().filter { it != name }
                SavedPlace(name, c[1].jsonPrimitive.double, c[0].jsonPrimitive.double, detail.joinToString(", "))
            }
        }.getOrDefault(emptyList())
    }
}
