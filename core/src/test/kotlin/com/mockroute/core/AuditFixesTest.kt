package com.mockroute.core

import com.mockroute.core.geo.LatLon
import com.mockroute.core.plan.AutoSettings
import com.mockroute.core.plan.SegmentPlanSettings
import com.mockroute.core.plan.SpeedPlan
import com.mockroute.core.plan.SpeedProfileGenerator
import com.mockroute.core.route.RouteGeometry
import com.mockroute.core.route.RouteResult
import com.mockroute.core.route.RoutingProfile
import com.mockroute.core.route.StraightLineProvider
import com.mockroute.core.streets.OsmWay
import com.mockroute.core.streets.Overpass
import com.mockroute.core.streets.RoadGraph
import com.mockroute.core.timeline.Segment
import com.mockroute.core.timeline.SegmentKind
import com.mockroute.core.timeline.Timeline
import com.mockroute.core.timeline.TimelinePlanner
import com.mockroute.core.timeline.TimelineSources
import com.mockroute.core.traffic.SpeedProfileSample
import com.mockroute.core.traffic.TrafficAnalysis
import com.mockroute.core.traffic.TrafficMode
import com.mockroute.core.traffic.TrafficPlanner
import com.mockroute.core.traffic.TrafficProvider
import com.mockroute.core.zone.LocalFrame
import com.mockroute.core.zone.Polygon2
import com.mockroute.core.zone.Vec2
import kotlinx.coroutines.runBlocking
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Regression tests for the bugs found in the 1.0.1 audit. */
class AuditFixesTest {
    private val frame = LocalFrame(LatLon(40.4085, -3.7010))
    private fun ll(x: Double, y: Double) = frame.toLatLon(Vec2(x, y))
    private val zone = ZoneId.of("Europe/Madrid")
    private fun at(hour: Int) = ZonedDateTime.of(2026, 11, 11, hour, 0, 0, 0, zone).toEpochSecond()

    /** City route with a 90° turn every [leg] metres. */
    private fun stairs(d: Double, leg: Double): RouteGeometry {
        val pts = mutableListOf(ll(0.0, 0.0))
        var x = 0.0
        var y = 0.0
        var k = 0
        var left = d
        while (left > 1) {
            val s = minOf(leg, left)
            if (k++ % 2 == 0) x += s else y += s
            pts += ll(x, y)
            left -= s
        }
        return RouteGeometry.of(pts)
    }

    private fun sources(
        graph: RoadGraph? = null,
        route: (Segment.Route) -> RouteResult = { StraightLineProvider.build(it.inputs, it.profile) },
        traffic: () -> TrafficAnalysis? = { null },
    ) = object : TimelineSources {
        override suspend fun route(seg: Segment.Route) = route(seg)
        override suspend fun roadGraph(seg: Segment.StreetZone, frame: LocalFrame, polygon: Polygon2) = graph
        override suspend fun traffic(seg: Segment.Route, geometry: RouteGeometry, departEpochS: Long) = traffic()
        override val zone: ZoneId get() = this@AuditFixesTest.zone
    }

    private fun oneRoute(profile: RoutingProfile = RoutingProfile.Walk) =
        Timeline(anchor = ll(0.0, 0.0)).add(SegmentKind.Route, "r", profile).moveFreePoint(1, ll(400.0, 0.0))

    @Test
    fun durationsAreSpelledOut() {
        val expected = mapOf(0.0 to "0 s", 45.4 to "45 s", 59.7 to "1 min", 120.0 to "2 min", 150.0 to "2 min 30 s", 599.6 to "10 min", 1530.0 to "26 min", 3599.0 to "1 h 00 min", 3900.0 to "1 h 05 min", 21600.0 to "6 h 00 min")
        for ((s, text) in expected) assertEquals(text, Units.formatDuration(s))
        val g = stairs(1000.0, 1e9)
        val st = SegmentPlanSettings.defaults(RoutingProfile.Walk, 1000.0)
        val w = SpeedProfileGenerator.generate(SpeedProfileGenerator.Request(g, st, RoutingProfile.Walk, 1, targetTimeS = 120.0)).warning!!
        assertTrue("2 min" in w && ":" !in w, w)
    }

    @Test
    fun aPauseAtAnEndKeepsTheFixedPointStill() {
        val r = oneRoute()
        val trailing = r.add(SegmentKind.Pause, "p")
        assertTrue(trailing.isFixed(1) && trailing.isFixed(2))
        assertEquals(trailing, trailing.moveFreePoint(2, ll(900.0, 900.0)))
        assertFalse(trailing.isFixed(0))
        val leading = r.addAtStart(SegmentKind.Pause, "p")
        assertTrue(leading.isFixed(0) && leading.isFixed(1) && !leading.isFixed(2))
        assertEquals(leading, leading.moveFreePoint(0, ll(-50.0, 0.0)))
        // Alone, a pause is one free point; and once the pause is followed by a route its end is free again.
        val alone = Timeline(anchor = ll(0.0, 0.0)).add(SegmentKind.Pause, "p")
        assertEquals(ll(5.0, 5.0), alone.moveFreePoint(1, ll(5.0, 5.0)).anchor)
        val more = trailing.add(SegmentKind.Route, "r2")
        assertFalse(more.isFixed(3))
        assertEquals(ll(400.0, 0.0), more.moveFreePoint(3, ll(800.0, 0.0)).boundary(2))
    }

    @Test
    fun editingTheFirstStepKeepsTheRealLocationMark() {
        val t = oneRoute()
        assertTrue(t.anchorIsRealLocation)
        assertTrue(t.replace(0, t.segments[0].reroll()).anchorIsRealLocation)
        assertTrue(t.replaceKeepingFixed(0, t.segments[0].withAltitude(5.0)).anchorIsRealLocation)
        assertFalse(t.moveFreePoint(0, ll(3.0, 3.0)).anchorIsRealLocation)
    }

    @Test
    fun aTripSaysWhenAStepIsOnlyAStraightLineOrHasNoTraffic() = runBlocking {
        val t = oneRoute(RoutingProfile.Car)
        val fallback = TimelinePlanner.plan(t, at(12), sources(route = { StraightLineProvider.build(it.inputs, it.profile, "Offline. Using a straight line.") })).segments[0]
        assertTrue(fallback.trajectory != null && "straight line" in fallback.warning!!, "${fallback.warning}")
        val noTraffic = TimelinePlanner.plan(t, at(12), sources(traffic = { throw com.mockroute.core.traffic.TrafficException.QuotaExceeded("TomTom") })).segments[0]
        assertTrue(noTraffic.trajectory != null && "used up" in noTraffic.warning!!, "${noTraffic.warning}")
        // A straight line the user asked for is not a problem.
        assertNull(TimelinePlanner.plan(t, at(12), sources()).segments[0].warning)
    }

    @Test
    fun cancellingAPlanIsNotAnError() {
        assertFailsWith<CancellationException> {
            runBlocking { TimelinePlanner.plan(oneRoute(), at(12), sources(route = { throw CancellationException("stop") })) }
        }
    }

    @Test
    fun overpassTimeoutIsAProblemNotAnEmptyArea() {
        val timeout = """{"elements":[],"remark":"runtime error: Query timed out in \"query\" at line 3 after 61 seconds."}"""
        assertTrue("timed out" in assertFailsWith<Overpass.ServerProblem> { Overpass.parse(timeout) }.message!!)
        assertEquals(0, Overpass.parse("""{"elements":[]}""").size)
        assertTrue("timed out" in Overpass.problem(timeout)!!)
        assertNull(Overpass.problem("""{"elements":[{"type":"way","id":1,"tags":{"name":"x"}}]}"""))
    }

    @Test
    fun anAreaWithoutRoadsSaysSo() = runBlocking {
        val area = listOf(ll(0.0, 0.0), ll(300.0, 0.0), ll(300.0, 300.0), ll(0.0, 300.0))
        val f = LocalFrame(area[0])
        val empty = RoadGraph.build(emptyList(), Polygon2(area.map(f::toLocal)), f, RoutingProfile.Walk)
        var t = Timeline(anchor = ll(10.0, 10.0)).add(SegmentKind.Street, "s")
        val s = t.segments[0] as Segment.StreetZone
        t = t.replace(0, s.copy(zone = s.zone.copy(vertices = area, closed = true)).withEnd(ll(200.0, 200.0)))
        val e = TimelinePlanner.plan(t, at(12), sources(graph = empty)).segments[0].error!!
        assertTrue(e.startsWith("No streets to walk on"), e)
    }

    @Test
    fun loopRoadsArePartOfTheGraph() {
        val a = ll(100.0, 100.0)
        val ring = listOf(a, ll(200.0, 100.0), ll(200.0, 200.0), ll(100.0, 200.0), a)
        val loop = OsmWay(1, longArrayOf(1, 2, 3, 4, 1), ring, mapOf("highway" to "residential"))
        val stem = OsmWay(2, longArrayOf(9, 1), listOf(ll(10.0, 100.0), a), mapOf("highway" to "residential"))
        val area = Polygon2(listOf(Vec2(-1.0, -1.0), Vec2(300.0, -1.0), Vec2(300.0, 300.0), Vec2(-1.0, 300.0)))
        for (profile in listOf(RoutingProfile.Walk, RoutingProfile.Car)) {
            val g = RoadGraph.build(listOf(loop, stem), area, frame, profile)
            assertEquals(490.0, g.totalLengthM / 2, 1.0)
            // Any point of the ring can be used, and every edge still pairs with its opposite direction.
            val n = g.insertNode(Vec2(150.0, 200.0))
            assertTrue(g.dijkstra(n).first.all { it.isFinite() })
            for ((i, e) in g.edges.withIndex()) {
                val twin = g.edges[e.twin]
                assertTrue(twin.twin == i && twin.from == e.to && twin.to == e.from && kotlin.math.abs(twin.lengthM - e.lengthM) < 1e-6)
            }
        }
        // A one-way ring (only forward edges) stays usable too.
        val oneWay = OsmWay(1, longArrayOf(1, 2, 3, 4, 1), ring, mapOf("highway" to "residential", "oneway" to "yes"))
        assertEquals(400.0, RoadGraph.build(listOf(oneWay), area, frame, RoutingProfile.Car).totalLengthM, 1.0)
    }

    @Test
    fun carsSlowDownForUTurns() {
        val g = RouteGeometry.of(listOf(ll(0.0, 0.0), ll(500.0, 0.0), ll(0.0, 0.0)))
        val st = SegmentPlanSettings.defaults(RoutingProfile.Car, 1000.0)
        for (seed in 1L..20L) {
            val p = SpeedProfileGenerator.generate(SpeedProfileGenerator.Request(g, st, RoutingProfile.Car, seed))
            assertTrue(p.timeAtDistance(500.0).second <= SpeedProfileGenerator.U_TURN_SPEED_MPS + 0.05)
            assertTrue(p.maxSpeedMps > 5, "only the turn itself is slow")
        }
    }

    @Test
    fun crossingWaitsFitInsideTheProvidersTime() {
        for (hour in listOf(3, 12, 18)) for (d in listOf(500.0, 1500.0, 4000.0)) {
            val g = stairs(d, 300.0)
            val eta = g.lengthM / (5.0 / 3.6)
            val st = AutoSettings.forRoute(RoutingProfile.Walk, g.lengthM, eta, at(hour), zone).settings
            var stopped = 0
            for (seed in 1L..60L) {
                val stops = AutoSettings.crossingStops(g.lengthM, at(hour), zone, Random(seed))
                val p = SpeedProfileGenerator.generate(SpeedProfileGenerator.Request(g, st, RoutingProfile.Walk, seed, lockTime = true, stops = stops, flexible = true))
                assertNull(p.warning, "$hour h, $d m, seed $seed")
                assertEquals(st.time.distribution().mean, p.totalTimeS, 1.0)
                if (holds(p) > 0) stopped++
            }
            if (d > 500) assertTrue(stopped > 40, "the waits are shortened, not removed ($stopped/60)")
        }
    }

    private fun holds(p: SpeedPlan): Double = (1 until p.s.size).sumOf { if (p.s[it] == p.s[it - 1]) p.t[it] - p.t[it - 1] else 0.0 }

    /** Constant 30 km/h everywhere: every ~1.5 km chunk has the same average. */
    private object Steady : TrafficProvider {
        override val id = "steady"
        override val displayName = "Steady"
        override suspend fun profile(route: RouteGeometry, departureEpochS: Long, mode: TrafficMode): SpeedProfileSample {
            val o = DoubleArray(41) { route.lengthM * it / 40 }.toList()
            return SpeedProfileSample(departureEpochS, route.lengthM, route.lengthM / (30 / 3.6), offsetsM = o, timesS = o.map { it / (30 / 3.6) }, provider = "Steady")
        }
    }

    @Test
    fun shortTrafficRoutesCanReachTheProvidersTime() = runBlocking {
        for (d in listOf(1500.0, 3000.0)) {
            val g = stairs(d, 400.0)
            val a = TrafficPlanner.analyze(g, at(13), TrafficMode.Car, Steady, null, at(12), zone)
            for (seed in 1L..10L) {
                val p = SpeedProfileGenerator.generate(SpeedProfileGenerator.Request(g, a.settings, RoutingProfile.Car, seed, lockTime = true, localMedian = { a.medianSpeedAt(it) }))
                assertNull(p.warning)
                assertEquals(a.totalS, p.totalTimeS, 1.0)
            }
        }
    }

    @Test
    fun aStepAddedAfterShuffleAllStartsWithTheProvidersTime() = runBlocking {
        val src = sources(route = { StraightLineProvider.build(it.inputs, it.profile).copy(durationS = 400.0) })
        val t = oneRoute().rerollAll(99).add(SegmentKind.Route, "new").moveFreePoint(2, ll(900.0, 0.0))
        val p = TimelinePlanner.plan(t, at(3), src)
        assertNotEquals(400.0, p.segments[0].durationS, 0.6)
        assertEquals(400.0, p.segments[1].durationS, 0.6)
    }
}
