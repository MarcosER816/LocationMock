package com.mockroute.app.net

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.util.Log
import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import com.mockroute.core.geo.PlaceParser
import com.mockroute.core.geo.SavedPlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLEncoder
import java.util.Locale

/**
 * Finds places by name or address, without a key: positions typed or pasted are read on the phone; then the phone's own
 * search (Google Play services); then Photon (OpenStreetMap data, a free public server). Only asked when the user taps
 * Search, never while typing.
 */
class PlaceSearch(private val context: Context) {
    class Unavailable : Exception()

    /** Results near [near] (the middle of the map) come first. Throws [Unavailable] if nothing could be asked. */
    suspend fun search(text: String, near: LatLon?): List<SavedPlace> {
        val q = text.trim()
        PlaceParser.parse(q)?.let { return listOf(SavedPlace(coordinates(it), it.lat, it.lon)) }
        if (q.length < 2) return emptyList()
        val phone = phoneSearch(q, near)
        if (!phone.isNullOrEmpty()) return phone
        return photon(q, near) ?: if (phone != null) emptyList() else throw Unavailable()
    }

    /** Null = the phone has no such service, or it didn't answer. */
    @Suppress("DEPRECATION") // the new asynchronous calls need Android 13
    private suspend fun phoneSearch(q: String, near: LatLon?): List<SavedPlace>? {
        if (!Geocoder.isPresent()) return null
        return withTimeoutOrNull(8_000) {
            try {
                runInterruptible(Dispatchers.IO) {
                    val g = Geocoder(context, Locale.getDefault())
                    val local = near?.takeIf { it.lat in -89.0..89.0 && it.lon in -179.0..179.0 }
                        ?.let { g.getFromLocationName(q, 5, it.lat - 0.5, it.lon - 0.7, it.lat + 0.5, it.lon + 0.7) }.orEmpty()
                    (local + g.getFromLocationName(q, 5).orEmpty()).filter { it.hasLatitude() && it.hasLongitude() }.map { place(it, q) }
                        .fold(emptyList<SavedPlace>()) { kept, p -> if (kept.any { GeoMath.haversineMeters(it.point, p.point) < 30 }) kept else kept + p }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "phone search failed: ${e.javaClass.simpleName}")
                null
            }
        }
    }

    private fun place(a: Address, q: String): SavedPlace {
        val line = a.getAddressLine(0).orEmpty()
        // The feature name is often just a house number.
        val name = a.featureName?.takeIf { it.any(Char::isLetter) && it.length > 2 } ?: line.substringBefore(',').ifEmpty { q }
        return SavedPlace(name, a.latitude, a.longitude, line.takeIf { it != name }.orEmpty())
    }

    private suspend fun photon(q: String, near: LatLon?): List<SavedPlace>? = try {
        // Roughly where the map is (a tenth of a degree, about 10 km): enough to prefer the right town.
        val bias = near?.let { String.format(Locale.US, "&lat=%.1f&lon=%.1f", it.lat, it.lon) }.orEmpty()
        val r = HttpJson.get("https://photon.komoot.io/api/?q=${URLEncoder.encode(q, "UTF-8")}&limit=8$bias")
        r.body?.takeIf { r.code in 200..299 }?.let(SavedPlace::fromPhoton)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Photon failed: ${e.javaClass.simpleName}")
        null
    }

    companion object {
        private const val TAG = "PlaceSearch"
        fun coordinates(p: LatLon): String = String.format(Locale.US, "%.5f, %.5f", p.lat, p.lon)
    }
}
