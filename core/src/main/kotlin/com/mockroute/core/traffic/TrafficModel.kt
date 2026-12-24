package com.mockroute.core.traffic

import com.mockroute.core.route.RouteGeometry
import kotlinx.serialization.Serializable

/** Car or bus (bus = car speeds with bus rules applied on top, see [TrafficPlanner]). */
@Serializable
enum class TrafficMode { Car, Bus }

/** A congested stretch reported by the provider (distances along OUR route geometry, m). */
@Serializable
data class TrafficSection(
    val startM: Double,
    val endM: Double,
    val effectiveSpeedKmh: Double? = null,
    val delayS: Double = 0.0,
    /** 0 unknown, 1 minor, 2 moderate, 3 major, 4 undefined (TomTom). */
    val magnitude: Int = 0,
    val category: String? = null,
)

/**
 * One provider answer for one departure time: a cumulative time-vs-distance profile along OUR geometry
 * (`offsetsM[i]` reached after `timesS[i]` seconds), the summary times and the congested sections.
 */
@Serializable
data class SpeedProfileSample(
    val departureEpochS: Long,
    val lengthM: Double,
    val travelTimeS: Double,
    val noTrafficTimeS: Double? = null,
    val historicTimeS: Double? = null,
    val liveTimeS: Double? = null,
    val offsetsM: List<Double>,
    val timesS: List<Double>,
    val sections: List<TrafficSection> = emptyList(),
    val provider: String,
    /** How closely the provider followed our path (see [PathMatch]). */
    val match: PathMatch = PathMatch.Exact,
) {
    init {
        require(offsetsM.size == timesS.size && offsetsM.size >= 2) { "profile needs ≥ 2 points" }
    }

    /** Seconds after departure at which [s] metres are reached (linear between profile points, clamped). */
    fun timeAt(s: Double): Double {
        if (s <= offsetsM.first()) return timesS.first()
        if (s >= offsetsM.last()) return timesS.last()
        var lo = 0
        var hi = offsetsM.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (offsetsM[mid] <= s) lo = mid else hi = mid
        }
        val ds = offsetsM[hi] - offsetsM[lo]
        val f = if (ds > 0) (s - offsetsM[lo]) / ds else 0.0
        return timesS[lo] + f * (timesS[hi] - timesS[lo])
    }
}

/** Disk-cache envelope: the save time lives in the file (File.lastModified() is unreliable on some phones). */
@Serializable
data class CachedSample(val savedAtMs: Long, val sample: SpeedProfileSample)

/** How the provider's route relates to our traced geometry. */
@Serializable
enum class PathMatch(val label: String) {
    /** Rebuilt from our points (supporting points). */
    Exact("exact path"),
    /** Routed through waypoint circles along our path: nearly the same roads. */
    Corridor("approximate path (corridor)"),
    /** Plain A→B: the provider's own route; mapped onto ours by distance fraction. */
    Direct("A→B only (provider's own route)"),
}

interface TrafficProvider {
    val id: String
    val displayName: String

    /** Typical (historic) traffic along [route] for a departure at [departureEpochS] (must be in the future). */
    suspend fun profile(route: RouteGeometry, departureEpochS: Long, mode: TrafficMode): SpeedProfileSample
}

/** Traffic failures with user-facing messages (the automatic time then comes from the route provider). */
sealed class TrafficException(val userMessage: String, cause: Throwable? = null) : Exception(userMessage, cause) {
    class MissingKey(p: String) : TrafficException("Traffic needs a $p API key (Settings → Traffic (Car/Bus)). Without it, the time comes from the route provider.")
    class Unauthorized(p: String) : TrafficException("$p rejected the API key. Check it in Settings → Traffic (Car/Bus).")
    class QuotaExceeded(p: String) : TrafficException("$p daily quota used up (or rate limited). Until then, the time comes from the route provider.")
    class NoRoute(p: String, detail: String?) : TrafficException("$p couldn't follow this route${detail?.let { ": $it" } ?: ""}.")

    /** TomTom couldn't rebuild OUR path from supporting points (CANNOT_RESTORE_BASEROUTE / MAP_MATCHING_FAILURE). */
    class RestoreFailed(p: String, detail: String?) : TrafficException("$p couldn't follow the traced path${detail?.let { ": $it" } ?: ""}.")
    class Network(p: String, cause: Throwable?) : TrafficException("Can't reach $p (offline?).", cause)
    class Http(p: String, val code: Int, detail: String?) : TrafficException("$p error $code${detail?.let { ": $it" } ?: ""}")
    class Parse(p: String, cause: Throwable?) : TrafficException("Unexpected response from $p.", cause)
}
