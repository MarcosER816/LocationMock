package com.mockroute.core.plan

import com.mockroute.core.dist.BoundedGamma
import com.mockroute.core.plan.SpeedProfileGenerator.Stop
import com.mockroute.core.route.RoutingProfile
import com.mockroute.core.traffic.TrafficAnalysis
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Data-driven default speed & time for a ROUTE step, used whenever the user hasn't set them by hand.
 *
 * Priority:
 * 1. **Car/Bus with a TomTom analysis** for the step's departure (historic speeds, time-dependent ETA, speed limits
 *    inside TomTom's model) → its fitted settings (Stage 5).
 * 2. **The router's ETA** exactly as given (OpenRouteService/GraphHopper durations already use road classes and
 *    speed limits): time mean = ETA, speed mean = distance / ETA. No congestion factor and nothing added.
 * 3. **Standard urban speeds for the hour** (walk 4.8 km/h; run 10; bike 16; car night 40 / day 30 / peak 20; bus 0.8 × car).
 *
 * Walking adds **street-crossing waits**: a crossing about every 150 m; at each you stop with a probability and for a
 * gamma-distributed wait that depend on the hour (busier traffic → more red lights and longer waits). The waits are
 * real v = 0 holds in the plan ([crossingStops]) of trip steps; a single route has none. Their expected total is
 * added to the time mean only where they happen and only for the standard speeds (3); a router's ETA already is the
 * whole time, so the waits have to fit inside it.
 *
 * The app's own limits (100 km/h, 6 h, the acceleration) come before the source's time: [Result.limited] says when they
 * change it. A route that doesn't fit in 6 h at all gives settings that are not feasible (never an exception).
 *
 * Time: CV 12 % around the mean (±3 sd, ≥ physical minimum, ≤ 6 h). Speed: CV 20 % (walk 12 %) around the average
 * (distance / ETA, or the standard speed), bounds ±60 % (walk ±30 %), ≤ 100 km/h. [Variation] scales the speed's part.
 */
object AutoSettings {
    enum class Period(val label: String) { Night("night"), MorningPeak("morning rush"), Day("daytime"), EveningPeak("evening rush") }

    enum class Source { Traffic, Provider, Standard }

    data class Result(
        val settings: SegmentPlanSettings,
        val kind: Source,
        val source: String,
        val expectedWaitS: Double,
        /** The source's time isn't possible within the app's limits: the settings' time is another one. */
        val limited: Boolean = false,
    )

    const val CROSSING_SPACING_M = 150.0
    private const val LIMITED = ", adjusted to the speed and time limits"

    fun period(epochS: Long, zone: ZoneId): Period {
        val z = Instant.ofEpochSecond(epochS).atZone(zone)
        val weekend = z.dayOfWeek == DayOfWeek.SATURDAY || z.dayOfWeek == DayOfWeek.SUNDAY
        val h = z.hour
        return when {
            h < 6 || h >= 22 -> Period.Night
            !weekend && h in 7..9 -> Period.MorningPeak
            !weekend && h in 17..19 -> Period.EveningPeak
            else -> Period.Day
        }
    }

    /** Standard urban average speed (km/h) for [profile] in [p]. */
    fun standardKmh(profile: RoutingProfile, p: Period): Double {
        val car = when (p) {
            Period.Night -> 40.0
            Period.Day -> 30.0
            Period.MorningPeak, Period.EveningPeak -> 20.0
        }
        return when (profile) {
            RoutingProfile.Walk -> if (p == Period.Night) 5.0 else 4.8
            RoutingProfile.Run -> 10.0
            RoutingProfile.Bike -> 16.0
            RoutingProfile.Car -> car
            RoutingProfile.Bus -> max(15.0, 0.8 * car)
        }
    }

    /** Crossing behaviour by period: (probability of having to stop, mean wait s). */
    fun crossing(p: Period): Pair<Double, Double> = when (p) {
        Period.Night -> 0.3 to 12.0
        Period.Day -> 0.5 to 22.0
        Period.MorningPeak, Period.EveningPeak -> 0.6 to 30.0
    }

    fun crossingCount(distanceM: Double): Int = max(0, ((distanceM - 80.0) / CROSSING_SPACING_M).toInt())

    fun expectedCrossingWaitS(distanceM: Double, p: Period): Double {
        val (prob, mean) = crossing(p)
        return crossingCount(distanceM) * prob * mean
    }

    /** Sampled crossing stops along a walking route (positions every ~150 m, not within 40 m of the ends). */
    fun crossingStops(distanceM: Double, departEpochS: Long, zone: ZoneId, rng: Random): List<Stop> {
        val p = period(departEpochS, zone)
        val (prob, mean) = crossing(p)
        val wait = BoundedGamma.withMean(0.0, 120.0, 2.0, mean)
        val n = crossingCount(distanceM)
        return (1..n).mapNotNull { k ->
            val at = (k * CROSSING_SPACING_M + rng.nextDouble(-30.0, 30.0)).coerceIn(40.0, distanceM - 40.0)
            if (rng.nextDouble() < prob) Stop(at, wait.sample(rng).coerceAtLeast(3.0)) else null
        }
    }

    fun forRoute(
        profile: RoutingProfile,
        distanceM: Double,
        providerEtaS: Double?,
        departEpochS: Long,
        zone: ZoneId,
        traffic: TrafficAnalysis? = null,
        /** True for trip steps, which stop at street crossings when walking. */
        crossings: Boolean = false,
    ): Result {
        val p = period(departEpochS, zone)
        val clock = "%02d:%02d".format(Instant.ofEpochSecond(departEpochS).atZone(zone).hour, Instant.ofEpochSecond(departEpochS).atZone(zone).minute)
        if (traffic != null && profile.inTraffic) {
            val st = traffic.settings.copy(autoFromTraffic = true)
            val limited = Feasibility.tMinPhys(distanceM, st.vMax, st.aMaxMps2) > traffic.totalS * 1.02 || traffic.totalS > CoupledSliders.T_CAP
            return Result(st, Source.Traffic, "TomTom traffic at $clock" + if (limited) LIMITED else "", 0.0, limited)
        }
        val wait = if (crossings && profile == RoutingProfile.Walk) expectedCrossingWaitS(distanceM, p) else 0.0
        // The provider's own time is the default (user rule 2026-11-10): time mean = the router's ETA, speed mean =
        // distance / ETA, with no extra factors. Only without an ETA do we fall back to a standard speed for the hour
        // (plus the expected crossing waits when walking).
        val fromProvider = providerEtaS != null && providerEtaS > 0
        val (moving, source) = when {
            fromProvider -> providerEtaS to "route provider's time"
            else -> distanceM / (standardKmh(profile, p) / 3.6) to "standard ${p.label} speed at $clock"
        }
        val sourceLabel = if (wait > 0 && !fromProvider) "$source + crossings" else source
        val preset = AccelerationPreset.defaultFor(profile)
        val tMean = if (fromProvider) moving else moving + wait
        val settings = around(profile, distanceM, distanceM / moving.coerceAtLeast(1.0), tMean, Variation.Natural, preset.aMps2, preset)
        val limited = abs(settings.time.center - tMean) > max(1.0, 0.02 * tMean) || !settings.feasibility(distanceM).feasible
        return Result(settings, if (fromProvider) Source.Provider else Source.Standard, sourceLabel + if (limited) LIMITED else "", wait, limited)
    }

    /** How much the speed changes along the way. */
    enum class Variation(val label: String, val factor: Double) { Steady("Steady", 0.35), Natural("Natural", 1.0), Irregular("Irregular", 1.4) }

    private fun naturalSpread(profile: RoutingProfile) = if (profile.onFoot) 0.30 else if (profile == RoutingProfile.Bike) 0.45 else 0.60

    /**
     * The simple way to set speed & time by hand: the whole route in [totalS] seconds. Speed and time then always
     * agree (speed = distance / time).
     */
    fun forTime(
        profile: RoutingProfile,
        distanceM: Double,
        totalS: Double,
        variation: Variation = Variation.Natural,
        aMaxMps2: Double = AccelerationPreset.defaultFor(profile).aMps2,
        accelPreset: AccelerationPreset? = AccelerationPreset.defaultFor(profile),
    ): SegmentPlanSettings = around(profile, distanceM, distanceM / totalS.coerceAtLeast(1.0), totalS, variation, aMaxMps2, accelPreset)

    /** Which [Variation] [s] was made with, or null if its ranges were set one by one. */
    fun variationOf(profile: RoutingProfile, s: SegmentPlanSettings): Variation? {
        val mean = s.speed.center
        if (s.speed.centerKind != CenterKind.Mean || mean <= 0) return null
        val spread = 1 - s.speed.lo / mean
        return Variation.entries.firstOrNull { abs(spread - naturalSpread(profile) * it.factor) < 0.02 }
    }

    /** The slowest and fastest average speed (km/h) that make sense for [profile]. */
    fun paceRangeKmh(profile: RoutingProfile): ClosedFloatingPointRange<Double> = when (profile) {
        RoutingProfile.Walk -> 1.5..8.0
        RoutingProfile.Run -> 5.0..20.0
        RoutingProfile.Bike -> 6.0..45.0
        RoutingProfile.Car -> 5.0..95.0
        RoutingProfile.Bus -> 5.0..80.0
    }

    /** Shortest and longest total time (s) for [distanceM] by hand; an empty range if it can't fit in 6 h. */
    fun timeRangeS(
        profile: RoutingProfile,
        distanceM: Double,
        aMaxMps2: Double = AccelerationPreset.defaultFor(profile).aMps2,
        variation: Variation = Variation.Natural,
    ): ClosedFloatingPointRange<Double> {
        val kmh = paceRangeKmh(profile)
        // The top speed is k × the average. t ≥ 1.02 · (d/v_top + v_top/a) with v_top = k·d/t, solved for t; and the
        // same at 100 km/h, where the app's limit cuts v_top.
        val k = 1 + naturalSpread(profile) * variation.factor
        val toSpeedUp = kotlin.math.sqrt(1.02 * k * distanceM / (aMaxMps2 * (1 - 1.02 / k)))
        val atLimit = 1.02 * Feasibility.tMinPhys(distanceM, 100 / 3.6, aMaxMps2)
        val fastest = max(distanceM / (kmh.endInclusive / 3.6), 1.01 * max(toSpeedUp, atLimit))
        return fastest..min(CoupledSliders.T_CAP * 0.99, max(fastest, distanceM / (kmh.start / 3.6)))
    }

    private fun around(
        profile: RoutingProfile,
        distanceM: Double,
        speedMps: Double,
        tMean: Double,
        variation: Variation,
        aMaxMps2: Double,
        preset: AccelerationPreset?,
    ): SegmentPlanSettings {
        val vMean = speedMps.coerceIn(0.5, 100 / 3.6)
        val spread = naturalSpread(profile) * variation.factor
        val vLo = vMean * (1 - spread)
        val vHi = min(100 / 3.6, vMean * (1 + spread))
        val cvV = (if (profile.onFoot) 0.12 else 0.20) * variation.factor
        val speedG = BoundedGamma.withMeanVariance(vLo, vHi, vMean, (cvV * vMean).let { it * it })
        val sd = 0.12 * tMean
        val tPhys = Feasibility.tMinPhys(distanceM, vHi, aMaxMps2) * 1.02
        // Too long for 6 h even at the top speed: keep a valid range, which then simply isn't feasible.
        val tLo = max(tPhys, tMean - 3 * sd).coerceAtMost(CoupledSliders.T_CAP - 600)
        val tHi = min(CoupledSliders.T_CAP, max(tLo + 60, tMean + 3 * sd))
        val tM = tMean.coerceIn(tLo + 1e-3 * (tHi - tLo), tHi - 1e-3 * (tHi - tLo))
        val timeG = BoundedGamma.withMeanVariance(tLo, tHi, tM, sd * sd)
        return SegmentPlanSettings(
            speed = GammaSetting(vLo, vHi, vMean, speedG.shape),
            time = GammaSetting(tLo, tHi, tM, timeG.shape),
            aMaxMps2 = aMaxMps2,
            accelPreset = preset,
        )
    }
}
