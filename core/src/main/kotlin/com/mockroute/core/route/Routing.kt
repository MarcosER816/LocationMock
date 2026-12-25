package com.mockroute.core.route

import com.mockroute.core.geo.LatLon
import kotlinx.serialization.Serializable

@Serializable
enum class RoutingProfile(val label: String) {
    Walk("Walk"),
    Run("Run"),
    Bike("Bike"),
    Car("Car"),
    Bus("Bus"),
    ;

    /** Uses pavements, footpaths and stairs, in both directions. */
    val onFoot: Boolean get() = this == Walk || this == Run

    /** Held up by road traffic (TomTom). */
    val inTraffic: Boolean get() = this == Car || this == Bus

    /** The router's own time is meant for this way of moving (nobody routes for runners: that is a walker's time). */
    val routerKnowsTime: Boolean get() = this != Run
}

/** Attributes that hold over [startM, endM) along the route geometry. */
@Serializable
data class RouteSpan(
    val startM: Double,
    val endM: Double,
    val speedLimitKmh: Double? = null,
    val roadClass: String? = null,
)

@Serializable
data class RouteResult(
    val geometry: RouteGeometry,
    /** Provider-reported distance (falls back to geometry length). */
    val distanceM: Double,
    /** Provider-reported travel time in seconds, if any. */
    val durationS: Double? = null,
    val providerId: String,
    val profile: RoutingProfile,
    val spans: List<RouteSpan> = emptyList(),
    /** True when this is a straight-line stand-in for a failed/unavailable router. */
    val isFallback: Boolean = false,
    /** User-facing notice explaining a fallback. */
    val notice: String? = null,
) {
    companion object {
        /** Concatenates consecutive legs (end of leg i == start of leg i+1) into one result. */
        fun concat(legs: List<RouteResult>, profile: RoutingProfile): RouteResult? {
            if (legs.isEmpty()) return null
            var geometry = RouteGeometry.EMPTY
            val spans = mutableListOf<RouteSpan>()
            var durationKnown = true
            var duration = 0.0
            for (leg in legs) {
                val offset = geometry.lengthM
                spans += leg.spans.map { it.copy(startM = it.startM + offset, endM = it.endM + offset) }
                geometry += leg.geometry
                if (leg.durationS == null) durationKnown = false else duration += leg.durationS
            }
            return RouteResult(
                geometry = geometry,
                distanceM = legs.sumOf { it.distanceM },
                durationS = if (durationKnown) duration else null,
                providerId = legs.map { it.providerId }.distinct().joinToString("+"),
                profile = profile,
                spans = spans,
                isFallback = legs.any { it.isFallback },
                notice = legs.firstNotNullOfOrNull { it.notice },
            )
        }
    }
}

/** Disk-cache envelope for routing results (save time stored in the file). */
@Serializable
data class CachedRoute(val savedAtMs: Long, val result: RouteResult)

interface RoutingProvider {
    /** Stable id used for cache keys and display, e.g. "ors". */
    val id: String
    val displayName: String

    /** Routes through [points] (≥ 2) in order. Throws [RoutingException] on failure. */
    suspend fun route(points: List<LatLon>, profile: RoutingProfile): RouteResult
}

/** Routing failures with user-friendly messages. */
sealed class RoutingException(val userMessage: String, cause: Throwable? = null) : Exception(userMessage, cause) {
    class MissingKey(provider: String) : RoutingException("Straight lines for now. To follow the streets, add the free $provider key in Settings.")
    class Unauthorized(provider: String) : RoutingException("$provider doesn't accept the key. Check it in Settings.")
    class Forbidden(provider: String) :
        RoutingException("$provider said no: the key is wrong or not active yet, or today's free routes are used up.")
    class RateLimited(provider: String) :
        RoutingException("Too many routes at once for $provider. Wait a minute and try again.")
    class NoRoute(provider: String, detail: String?) :
        RoutingException("$provider finds no way here. Choose points closer to a street.")
    class Network(provider: String, cause: Throwable?) :
        RoutingException("Can't reach $provider: check the internet connection. Straight lines for now.", cause)
    class Http(provider: String, code: Int, detail: String?) :
        RoutingException("$provider doesn't work right now (error $code).")
    class Parse(provider: String, cause: Throwable?) :
        RoutingException("$provider sent an answer the app doesn't understand.", cause)
}
