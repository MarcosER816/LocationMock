package com.mockroute.app.ui

import com.mockroute.core.Units
import com.mockroute.core.geo.LatLon
import com.mockroute.core.plan.PlanRendering
import com.mockroute.core.plan.SegmentPlanSettings
import com.mockroute.core.plan.SpeedColorScale
import com.mockroute.core.plan.SpeedPlan
import com.mockroute.core.plan.SpeedProfileGenerator
import com.mockroute.core.route.RouteGeometry
import com.mockroute.core.route.RoutingProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.random.Random

/** Everything the map/sheet needs to show a generated plan (rendering precomputed off the main thread). */
class GeneratedPlan(
    val plan: SpeedPlan,
    val geometry: RouteGeometry,
    val settings: SegmentPlanSettings,
    val scale: SpeedColorScale,
    /** GeoJSON FeatureCollection of coloured LineString chunks (property "color"). */
    val chunksJson: String,
    val midpoint: LatLon,
    /** "1 h 12 min · 5.1 km/h". */
    val label: String,
)

sealed interface PlanStatus {
    data object NoRoute : PlanStatus
    data object Infeasible : PlanStatus
    data object Generating : PlanStatus
    data class Ready(val generated: GeneratedPlan) : PlanStatus
}

/**
 * The route to plan. [etaS]: how long the router says it takes, for this [profile] (null: unknown, or still asking). Part
 * of the value on purpose: walking and driving may share the very same line and differ only in the time.
 */
data class RouteToPlan(val geometry: RouteGeometry?, val profile: RoutingProfile, val etaS: Double?)

/**
 * Regenerates the plan (debounced 250 ms, on Dispatchers.Default, newest wins) whenever the route, the plan
 * settings, the profile, the seed or "Keep duration" change.
 */
@OptIn(FlowPreview::class)
class PlanController(
    private val scope: CoroutineScope,
    private val route: StateFlow<RouteToPlan>,
    /** Speed & time set by hand for this route; null = automatic (the provider's values). */
    private val settings: StateFlow<SegmentPlanSettings?>,
    private val traffic: StateFlow<TrafficStatus>,
) {
    private val _seed = MutableStateFlow(Random.nextLong(1, Long.MAX_VALUE))
    val seed: StateFlow<Long> = _seed.asStateFlow()

    private val _lockTime = MutableStateFlow(false)
    val lockTime: StateFlow<Boolean> = _lockTime.asStateFlow()

    private val _status = MutableStateFlow<PlanStatus>(PlanStatus.NoRoute)
    val status: StateFlow<PlanStatus> = _status.asStateFlow()

    /**
     * The route and settings that have been shuffled at least once; until then the plan takes exactly the time that is
     * shown (the provider's, or the one set by hand).
     */
    @Volatile private var shuffledFor: Pair<RouteGeometry?, SegmentPlanSettings?>? = null

    fun reroll() {
        shuffledFor = route.value.geometry to settings.value
        _seed.value = Random.nextLong(1, Long.MAX_VALUE)
    }

    /** "Keep duration": the time of the plan on screen, for as long as the route and its settings stay the same. */
    private class Held(val geometry: RouteGeometry, val settings: SegmentPlanSettings, val timeS: Double)

    @Volatile private var held: Held? = null

    fun setLockTime(lock: Boolean) {
        held = (_status.value as? PlanStatus.Ready)?.generated?.takeIf { lock }?.let { Held(it.geometry, it.settings, it.plan.targetTimeS) }
        _lockTime.value = lock
    }

    init {
        scope.launch {
            combine(route, settings, _seed, _lockTime, traffic) { r, s, seed, lock, tr ->
                // Use predicted chunk speeds as the copula's local median when the analysis is for this route.
                val median = (tr as? TrafficStatus.Ready)?.takeIf { it.geometry == r.geometry }?.analysis
                // First plan of a route = exactly the time shown; Shuffle then samples around it.
                Inputs(r, s, seed, lock || shuffledFor != (r.geometry to s), median)
            }
                .distinctUntilChanged()
                .debounce(250)
                .collectLatest { inp -> _status.value = compute(inp) }
        }
    }

    private data class Inputs(
        val route: RouteToPlan,
        val settings: SegmentPlanSettings?,
        val seed: Long,
        val lock: Boolean,
        val traffic: com.mockroute.core.traffic.TrafficAnalysis?,
    )

    private suspend fun compute(inp: Inputs): PlanStatus {
        val g = inp.route.geometry
        val profile = inp.route.profile
        if (g == null || g.size < 2 || g.lengthM < 1.0) return PlanStatus.NoRoute
        // Not set by the user → data-driven: traffic (car/bus with TomTom), the router's own time, or a standard speed.
        val st = inp.settings ?: com.mockroute.core.plan.AutoSettings.forRoute(
            profile, g.lengthM, inp.route.etaS, System.currentTimeMillis() / 1000 + 60, java.time.ZoneId.systemDefault(), inp.traffic,
        ).settings
        if (!st.feasibility(g.lengthM).feasible) return PlanStatus.Infeasible
        _status.value = PlanStatus.Generating
        return withContext(Dispatchers.Default) {
            val plan = SpeedProfileGenerator.generate(
                SpeedProfileGenerator.Request(
                    g, st, profile, inp.seed, lockTime = inp.lock, flexible = inp.settings == null || com.mockroute.core.plan.AutoSettings.variationOf(profile, inp.settings) != null,
                    targetTimeS = held?.takeIf { it.geometry == g && it.settings == st }?.timeS,
                    localMedian = inp.traffic?.let { a -> { s: Double -> a.medianSpeedAt(s) } },
                ),
            )
            val scale = SpeedColorScale.forPlan(plan, st)
            // ≤ ~1000 features even for long routes.
            val chunkM = maxOf(30.0, g.lengthM / 1000.0)
            val chunks = PlanRendering.chunks(g, plan, scale, chunkM)
            val json = buildString(chunks.size * 120) {
                append("""{"type":"FeatureCollection","features":[""")
                chunks.forEachIndexed { i, c ->
                    if (i > 0) append(',')
                    append("""{"type":"Feature","properties":{"color":"""")
                    append(SpeedColorScale.toHex(c.argb))
                    append(""""},"geometry":{"type":"LineString","coordinates":[""")
                    c.points.forEachIndexed { j, p ->
                        if (j > 0) append(',')
                        append('[').append(p.lon).append(',').append(p.lat).append(']')
                    }
                    append("]}}")
                }
                append("]}")
            }
            PlanStatus.Ready(
                GeneratedPlan(
                    plan = plan,
                    geometry = g,
                    settings = st,
                    scale = scale,
                    chunksJson = json,
                    midpoint = g.pointAtDistance(g.lengthM / 2).position,
                    label = "${durationLabel(plan.totalTimeS)} · ${String.format(Locale.US, "%.1f km/h", plan.averageSpeedMps * 3.6)}",
                ),
            )
        }
    }

    companion object {
        /** "1 h 12 min" / "24 min" / "2 min 30 s" / "45 s". */
        fun durationLabel(seconds: Double): String = Units.formatDuration(seconds)
    }
}
