package com.mockroute.core.plan

import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import com.mockroute.core.route.RouteGeometry
import com.mockroute.core.route.RoutingProfile
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Rules that used to contradict each other (whole-app check, 1.0.3). */
class ConsistencyTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private fun auto(p: RoutingProfile, d: Double, eta: Double?, crossings: Boolean = false) = AutoSettings.forRoute(p, d, eta, 1_798_100_000, madrid, crossings = crossings)
    private fun straight(d: Double) = LatLon(40.0, -3.0).let { RouteGeometry.of(listOf(it, GeoMath.destination(it, 90.0, d))) }

    /** "The provider's time" against "at most 6 h and 100 km/h": this used to crash. */
    @Test
    fun longRoutesNeverCrashAndSayTheyAreLimited() {
        for ((p, d, eta) in listOf(
            Triple(RoutingProfile.Walk, 45_000.0, 32_400.0), Triple(RoutingProfile.Walk, 40_000.0, null),
            Triple(RoutingProfile.Car, 700_000.0, 25_200.0), Triple(RoutingProfile.Bus, 5_000_000.0, 200_000.0),
        )) {
            val r = auto(p, d, eta)
            assertTrue(r.limited && !r.settings.feasibility(d).feasible, "$p $d")
            assertTrue(r.settings.tMin < r.settings.tMax && r.settings.tMax <= CoupledSliders.T_CAP)
        }
        val motorway = auto(RoutingProfile.Car, 200_000.0, 6_600.0) // 109 km/h on average
        assertTrue(motorway.limited && motorway.settings.feasibility(200_000.0).feasible)
        assertFalse(auto(RoutingProfile.Car, 20_000.0, 1_500.0).limited)
    }

    /** The first plan takes the provider's time also when the 6 h limit cuts the time range. */
    @Test
    fun firstPlanTakesTheProvidersTimeNearSixHours() {
        val r = auto(RoutingProfile.Walk, 28_000.0, 21_000.0)
        assertFalse(r.limited)
        val g = straight(28_000.0)
        val plan = SpeedProfileGenerator.generate(SpeedProfileGenerator.Request(g, r.settings, RoutingProfile.Walk, 5, lockTime = true, flexible = true))
        assertEquals(21_000.0, plan.totalTimeS, 1.0)
    }

    /** Waits at crossings only count where the walker really stops: in trips. */
    @Test
    fun crossingWaitsOnlyWhereTheyHappen() {
        val single = auto(RoutingProfile.Walk, 3_000.0, null)
        assertEquals(3_000.0 / single.settings.speed.center, single.settings.time.center, 1.0)
        assertEquals(0.0, single.expectedWaitS)
        val inTrip = auto(RoutingProfile.Walk, 3_000.0, null, crossings = true)
        assertTrue(inTrip.settings.time.center > single.settings.time.center + 60)
        assertEquals(0.0, auto(RoutingProfile.Walk, 5_000.0, 3_600.0, crossings = true).settings.time.center - 3_600.0, 1.0)
    }

    @Test
    fun contradictingAveragesAreReported() {
        val base = SegmentPlanSettings(GammaSetting(1.0, 2.0, 1.4, 5.0), GammaSetting(600.0, 3000.0, 1430.0, 4.0), 1.0)
        assertNull(base.paceConflict(2_000.0))
        val slow = assertNotNull(base.copy(time = base.time.copy(center = 2000.0)).paceConflict(2_000.0))
        assertEquals(1.0, slow, 1e-6)
        // The speed range limits it: 3000 s would need 0.67 m/s, but it never goes under 1.
        assertEquals(1.0, base.copy(time = base.time.copy(center = 3000.0)).paceConflict(2_000.0)!!, 1e-6)
    }

    /** Green / yellow / red are the plan's own slowest, average and fastest, whatever average speed was set. */
    @Test
    fun coloursDescribeThePlan() {
        val st = SegmentPlanSettings(GammaSetting(0.5, 3.0, 2.5, 5.0), GammaSetting(1000.0, 4000.0, 3000.0, 4.0), 1.0)
        val plan = SpeedProfileGenerator.generate(SpeedProfileGenerator.Request(straight(3_000.0), st, RoutingProfile.Walk, 3, lockTime = true))
        val c = SpeedColorScale.forPlan(plan, st)
        assertTrue(c.low < c.mid && c.mid < c.high)
        assertEquals(plan.maxSpeedMps, c.high, 1e-9)
        assertEquals(plan.averageSpeedMps, c.mid, 0.05)
        assertEquals(SpeedColorScale.RED, c.colorFor(plan.maxSpeedMps))
    }
}
