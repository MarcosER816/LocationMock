package com.mockroute.core

import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import com.mockroute.core.geo.PlaceParser
import com.mockroute.core.geo.SavedPlace
import com.mockroute.core.plan.AutoSettings
import com.mockroute.core.plan.AutoSettings.Variation
import com.mockroute.core.plan.GammaSetting
import com.mockroute.core.plan.SegmentPlanSettings
import com.mockroute.core.plan.SpeedProfileGenerator
import com.mockroute.core.route.OrsCodec
import com.mockroute.core.route.RouteGeometry
import com.mockroute.core.route.RoutingProfile
import com.mockroute.core.route.StraightLineProvider
import com.mockroute.core.streets.OsmWay
import com.mockroute.core.streets.RoadGraph
import com.mockroute.core.timeline.Gpx
import com.mockroute.core.timeline.RouteMode
import com.mockroute.core.timeline.Segment
import com.mockroute.core.timeline.SegmentKind
import com.mockroute.core.timeline.Timeline
import com.mockroute.core.timeline.TimelineFormatException
import com.mockroute.core.timeline.TimelinePlanner
import com.mockroute.core.timeline.TimelineSources
import com.mockroute.core.traffic.TrafficAnalysis
import com.mockroute.core.trajectory.HandControl
import com.mockroute.core.trajectory.ManualTrajectory
import com.mockroute.core.trajectory.PolylineTrajectory
import com.mockroute.core.trajectory.RepeatingTrajectory
import com.mockroute.core.trajectory.ReversedTrajectory
import com.mockroute.core.trajectory.StraightLineTrajectory
import com.mockroute.core.zone.LocalFrame
import com.mockroute.core.zone.Polygon2
import com.mockroute.core.zone.Vec2
import kotlinx.coroutines.runBlocking
import java.time.ZoneId
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 1.2.0: new ways of moving, moving by hand, repeating, reading places and GPX files, one slider for speed & time. */
class EasierAppTest {
    private val sol = LatLon(40.4168, -3.7038)
    private fun near(a: LatLon?, b: LatLon, m: Double = 5.0) = assertTrue(a != null && GeoMath.haversineMeters(a, b) < m, "$a is not $b")
    private fun line(d: Double) = RouteGeometry.of(listOf(sol, GeoMath.destination(sol, 60.0, d)))

    // ---- places --------------------------------------------------------------------------------------

    @Test fun readsPositionsAsPeopleWriteThem() {
        for (t in listOf(
            "40.4168, -3.7038", "40.4168,-3.7038", "40.4168 -3.7038", "(40.4168, -3.7038)", "40,4168; -3,7038", "40,4168 -3,7038",
            "40.4168° N, 3.7038° W", "40.4168 N 3.7038 O", "40°25'00.5\"N 3°42'13.7\"W", "40° 25' 0.5\" N, 3° 42' 13.7\" O",
            "geo:40.4168,-3.7038", "geo:0,0?q=40.4168,-3.7038(Sol)", "geo:40.4168,-3.7038?z=16",
            "https://www.google.com/maps/place/Sol/@40.5,-3.6,17z/data=!3m1!4b1!4m6!3m5!1s0x0!8m2!3d40.4168!4d-3.7038!16s",
            "https://maps.google.com/?q=40.4168,-3.7038", "https://www.google.com/maps/search/?api=1&query=40.4168%2C-3.7038",
            "https://www.google.com/maps/search/40.4168,+-3.7038?entry=tts", "https://www.openstreetmap.org/?mlat=40.4168&mlon=-3.7038#map=17/40.5/-3.6",
            "https://www.openstreetmap.org/#map=17/40.4168/-3.7038", "https://www.google.com/maps/@40.4168,-3.7038,15z",
        )) near(PlaceParser.parse(t), sol)
    }

    @Test fun namesAreNotPositions() {
        for (t in listOf("Calle Mayor 12, Madrid", "12", "", "Paris", "100, 200", "https://maps.app.goo.gl/abc123", "2 3 4")) assertNull(PlaceParser.parse(t), t)
    }

    @Test fun sharedTextGivesThePositionOrWhatToSearch() {
        near(PlaceParser.parseShared("Sol\nhttps://maps.google.com/?q=40.4168,-3.7038").point, sol)
        assertEquals("Sol", PlaceParser.parseShared("Sol\nhttps://maps.google.com/?q=40.4168,-3.7038").name)
        val short = PlaceParser.parseShared("Museo del Prado\nC. de Ruiz de Alarcón, 23\nhttps://maps.app.goo.gl/xyz")
        assertNull(short.point)
        assertEquals("Museo del Prado C. de Ruiz de Alarcón, 23", short.name)
        val geo = PlaceParser.parseGeo("geo:0,0?q=Museo+del+Prado")
        assertNull(geo.point)
        assertEquals("Museo del Prado", geo.name)
        assertEquals("Casa", PlaceParser.parseGeo("geo:0,0?q=40.4168,-3.7038(Casa)").name)
    }

    @Test fun readsTheAnswerOfThePlaceSearch() {
        val body = """{"type":"FeatureCollection","features":[
            {"type":"Feature","geometry":{"type":"Point","coordinates":[-3.6921,40.4138]},"properties":{"osm_key":"tourism","name":"Museo del Prado","street":"Calle de Ruiz de Alarcón","housenumber":"23","postcode":"28014","city":"Madrid","state":"Madrid","country":"España"}},
            {"type":"Feature","geometry":{"type":"Point","coordinates":[-3.7,40.42]},"properties":{"street":"Gran Vía","housenumber":"1","city":"Madrid"}},
            {"type":"Feature","geometry":{"type":"Point","coordinates":[1,2]},"properties":{}}]}"""
        val (prado, granVia) = SavedPlace.fromPhoton(body).also { assertEquals(2, it.size) }
        assertEquals("Museo del Prado", prado.name)
        assertEquals("Calle de Ruiz de Alarcón 23, 28014, Madrid, España", prado.detail)
        near(prado.point, LatLon(40.4138, -3.6921), 0.1)
        assertEquals("Gran Vía 1" to "Madrid", granVia.name to granVia.detail)
        assertEquals(emptyList(), SavedPlace.fromPhoton("<html>busy</html>"))
    }

    @Test fun savedPlacesComeBack() {
        val places = listOf(SavedPlace("Casa «1»", 40.4168, -3.7038, "Madrid"), SavedPlace("\"x\"", -1.0, 2.0))
        assertEquals(places, SavedPlace.decode(SavedPlace.encode(places)))
        assertEquals(emptyList(), SavedPlace.decode(null))
        assertEquals(emptyList(), SavedPlace.decode("broken"))
    }

    // ---- moving by hand -------------------------------------------------------------------------------

    @Test fun movesWhereItIsSteeredAndStops() {
        val c = HandControl()
        val t = ManualTrajectory(sol, c)
        assertEquals(sol, t.stateAt(5.0).position)
        c.steer(90.0, 1.4)
        var s = t.stateAt(5.0)
        for (k in 6..65) s = t.stateAt(k.toDouble())
        val d = GeoMath.haversineMeters(sol, s.position)
        assertTrue(d in 80.0..84.5, "$d m in 60 s at 1.4 m/s")
        assertEquals(90.0, s.bearingDeg, 0.5)
        assertEquals(1.4, s.speedMps, 1e-6)
        c.release()
        val stop = t.stateAt(69.0)
        assertEquals(0.0, stop.speedMps)
        assertEquals(stop.position, t.stateAt(100.0).position)
        assertEquals(stop.position, t.stateAt(80.0).position) // asked twice, or late: no jump back
        assertNull(t.durationSeconds)
    }

    @Test fun handSpeedIsNeverExceededAndALateTickDoesNotRunAway() {
        val c = HandControl().apply { steer(10.0, 500.0) }
        val t = ManualTrajectory(sol, c)
        var prev = t.stateAt(0.0)
        for (k in 1..60) {
            val s = t.stateAt(k.toDouble())
            assertTrue(GeoMath.haversineMeters(prev.position, s.position) <= HandControl.MAX_MPS + 0.01)
            prev = s
        }
        val before = prev.position
        assertTrue(GeoMath.haversineMeters(before, t.stateAt(3600.0).position) <= HandControl.MAX_MPS * 10 + 1)
    }

    // ---- repeating ------------------------------------------------------------------------------------

    @Test fun goesBackTheSameWay() {
        val base = StraightLineTrajectory(sol, GeoMath.destination(sol, 90.0, 140.0), 1.4)
        val r = RepeatingTrajectory(base)
        assertFalse(r.isLoop)
        assertNull(r.durationSeconds)
        assertEquals(base.stateAt(30.0), r.stateAt(30.0))
        near(r.stateAt(r.lapS + 10).position, base.stateAt(r.lapS - 10).position, 0.01)
        assertEquals(270.0, r.stateAt(r.lapS + 10).bearingDeg, 0.1)
        near(r.stateAt(2 * r.lapS).position, sol, 0.01)
        near(r.stateAt(2 * r.lapS + 7).position, base.stateAt(7.0).position, 0.01)
        assertEquals(listOf(0, 1, 2), listOf(1.0, r.lapS + 1, 2 * r.lapS + 1).map(r::lapAt))
        assertTrue(r.isReturning(r.lapS + 1) && !r.isReturning(2 * r.lapS + 1))
        // Never a jump, also where it turns.
        var prev = r.stateAt(0.0)
        for (k in 1..350) {
            val s = r.stateAt(k.toDouble())
            assertTrue(GeoMath.haversineMeters(prev.position, s.position) < 1.5)
            prev = s
        }
    }

    @Test fun aLoopGoesRoundAgain() {
        val far = GeoMath.destination(sol, 0.0, 100.0)
        val side = GeoMath.destination(sol, 90.0, 100.0)
        val r = RepeatingTrajectory(PolylineTrajectory(RouteGeometry.of(listOf(sol, far, side, sol)), 2.0))
        assertTrue(r.isLoop)
        assertEquals(r.stateAt(10.0).position.lat, r.stateAt(r.lapS + 10).position.lat, 1e-9)
        assertFalse(r.isReturning(r.lapS + 10))
    }

    @Test fun theWayBackEndsStandingStillAtTheStart() {
        val back = ReversedTrajectory(StraightLineTrajectory(sol, GeoMath.destination(sol, 90.0, 140.0), 1.4))
        near(back.stateAt(0.0).position, GeoMath.destination(sol, 90.0, 140.0), 0.01)
        assertEquals(270.0, back.stateAt(10.0).bearingDeg, 0.1)
        near(back.stateAt(back.durationSeconds).position, sol, 0.01)
        assertEquals(0.0, back.stateAt(back.durationSeconds + 60).speedMps)
    }

    // ---- bike and run ---------------------------------------------------------------------------------

    @Test fun runnersDoNotTakeTheWalkersTime() {
        val body = """{"features":[{"geometry":{"coordinates":[[-3.7038,40.4168],[-3.70,40.42]],"type":"LineString"},"properties":{"summary":{"distance":480.0,"duration":345.0}}}]}"""
        assertEquals(345.0, OrsCodec.parse(body, RoutingProfile.Walk).durationS)
        assertEquals(345.0, OrsCodec.parse(body, RoutingProfile.Bike).durationS)
        assertNull(OrsCodec.parse(body, RoutingProfile.Run).durationS)
        val auto = AutoSettings.forRoute(RoutingProfile.Run, 5000.0, null, 1_798_100_000, ZoneId.of("Europe/Madrid"))
        assertEquals(1800.0, auto.settings.time.center, 1.0) // 10 km/h
    }

    @Test fun everyWayOfMovingMakesAPlan() {
        for (p in RoutingProfile.entries) for (d in listOf(60.0, 900.0, 12_000.0)) {
            val st = AutoSettings.forRoute(p, d, null, 1_798_100_000, ZoneId.of("Europe/Madrid")).settings
            assertTrue(st.feasibility(d).feasible, "$p $d m")
            val plan = SpeedProfileGenerator.generate(SpeedProfileGenerator.Request(line(d), st, p, 7, lockTime = true, flexible = true))
            assertEquals(st.time.center, plan.totalTimeS, 1.0 + st.time.center * 0.01, "$p $d m")
        }
    }

    @Test fun bikesUseCyclewaysButNotStairsOrMotorways() {
        fun way(vararg tags: Pair<String, String>) = OsmWay(1, longArrayOf(1, 2), listOf(sol, sol), tags.toMap())
        fun ok(vararg tags: Pair<String, String>) = RoadGraph.usable(way(*tags), RoutingProfile.Bike)
        assertTrue(ok("highway" to "cycleway") && ok("highway" to "residential") && ok("highway" to "footway", "bicycle" to "yes"))
        assertFalse(ok("highway" to "steps") || ok("highway" to "motorway") || ok("highway" to "footway") || ok("highway" to "residential", "bicycle" to "no"))
        assertEquals(1, RoadGraph.direction(way("highway" to "residential", "oneway" to "yes"), RoutingProfile.Bike))
        assertEquals(0, RoadGraph.direction(way("highway" to "residential", "oneway" to "yes", "oneway:bicycle" to "no"), RoutingProfile.Bike))
        assertEquals(0, RoadGraph.direction(way("highway" to "residential", "oneway" to "yes"), RoutingProfile.Run))
    }

    // ---- one slider for speed & time -------------------------------------------------------------------

    @Test fun oneSliderKeepsSpeedAndTimeInAgreement() {
        for (p in RoutingProfile.entries) for (d in listOf(80.0, 1500.0, 20_000.0)) {
            for (f in listOf(0.0, 0.3, 1.0)) for (v in Variation.entries) {
                val range = AutoSettings.timeRangeS(p, d, variation = v)
                val t = range.start + f * (range.endInclusive - range.start)
                val st = AutoSettings.forTime(p, d, t, v)
                assertTrue(st.feasibility(d).feasible, "$p $d m in $t s, $v")
                assertEquals(t, st.time.typical(), 1.0 + 0.001 * t, "$p $d m, $v")
                assertEquals(v, AutoSettings.variationOf(p, st))
                assertNull(st.paceConflict(d))
            }
        }
    }

    @Test fun aRouteThatIsTooLongHasNoRange() {
        val r = AutoSettings.timeRangeS(RoutingProfile.Walk, 100_000.0)
        assertTrue(r.isEmpty())
    }

    @Test fun scalingKeepsTheShapeInsideTheLimit() {
        val s = GammaSetting(600.0, 1500.0, 900.0, 5.0)
        val twice = s.scaledTo(1800.0, 21_600.0)
        assertEquals(listOf(1200.0, 3000.0, 1800.0), listOf(twice.lo, twice.hi, twice.center))
        for (c in listOf(1.0, 900.0, 20_000.0, 21_600.0, 1e9)) {
            val x = s.scaledTo(c, 21_600.0)
            assertTrue(x.lo < x.center && x.center < x.hi && x.hi <= 21_600.0, "$c: $x")
        }
    }

    @Test fun theFirstPlanStaysExactlyAsLongAsAskedAndShufflesVary() {
        val pause = Timeline(anchor = sol).add(SegmentKind.Pause, "p")
        val sources = object : TimelineSources {
            override suspend fun route(seg: Segment.Route) = StraightLineProvider.build(seg.inputs, seg.profile)
            override suspend fun roadGraph(seg: Segment.StreetZone, frame: LocalFrame, polygon: Polygon2): RoadGraph? = null
            override suspend fun traffic(seg: Segment.Route, geometry: RouteGeometry, departEpochS: Long): TrafficAnalysis? = null
            override val zone: ZoneId get() = ZoneId.of("Europe/Madrid")
        }
        fun total(t: Timeline) = runBlocking { TimelinePlanner.plan(t, 1_798_100_000, sources) }.also { assertTrue(it.playable, "${it.segments.map { s -> s.error }}") }.totalS
        val asked = (pause.segments[0] as Segment.Pause).duration.typical()
        assertEquals(asked, total(pause), 0.5)
        assertTrue((1L..6L).map { total(pause.rerollAll(it)) }.distinct().size > 3)

        val corners = listOf(0.0 to 0.0, 60.0 to 0.0, 60.0 to 60.0, 0.0 to 60.0).map { (x, y) -> LocalFrame(sol).toLatLon(Vec2(x, y)) }
        val time = GammaSetting(300.0, 900.0, 600.0, 4.0)
        val st = SegmentPlanSettings.defaults(RoutingProfile.Walk, 100.0).copy(time = time)
        val area = Timeline(anchor = sol).add(SegmentKind.Indoor, "i").let { t ->
            val seg = t.segments[0] as Segment.IndoorZone
            t.replace(0, seg.copy(zone = seg.zone.copy(vertices = corners, closed = true), settings = st).withStart(corners[0]).withEnd(corners[1]))
        }
        assertEquals(600.0, total(area), 6.0)
    }

    @Test fun variationChangesHowMuchTheSpeedVaries() {
        val g = line(3000.0)
        val sd = Variation.entries.map { v ->
            val st = AutoSettings.forTime(RoutingProfile.Car, 3000.0, 360.0, v)
            val plan = SpeedProfileGenerator.generate(SpeedProfileGenerator.Request(g, st, RoutingProfile.Car, 3, lockTime = true, flexible = true))
            val vs = plan.v.toList().drop(40).dropLast(40)
            val m = vs.average()
            vs.sumOf { (it - m) * (it - m) } / vs.size
        }
        assertTrue(sd[0] < sd[1] && sd[1] < sd[2], "$sd")
    }

    // ---- GPX ------------------------------------------------------------------------------------------

    @Test fun readsAGpxTrackWithItsTimes() {
        val gpx = """<?xml version="1.0"?><gpx version="1.1" creator="x"><metadata><name>Run &amp; back</name></metadata><trk><trkseg>
            <trkpt lat="40.4168" lon="-3.7038"><ele>650</ele><time>2026-05-01T08:00:00Z</time></trkpt>
            <trkpt lon="-3.7038" lat="40.4268"><time>2026-05-01T08:03:20Z</time></trkpt>
            <trkpt lat='40.4368' lon='-3.7038'><time>2026-05-01T08:06:40Z</time></trkpt></trkseg></trk></gpx>"""
        val t = Gpx.read(gpx)
        assertEquals("Run & back", t.name)
        assertEquals(400.0, t.durationS)
        assertTrue(t.points.size in 2..3)
        val trip = Gpx.toTimeline(t.copy(durationS = 800.0), "a")
        val step = trip.segments.single() as Segment.Route
        assertEquals(RouteMode.FreeDraw, step.mode)
        assertEquals(RoutingProfile.Run, step.profile) // 2.2 km in 13 min
        assertEquals(800.0, assertNotNull(step.settings).time.center, 1.0)
        assertEquals(sol, trip.anchor)
        assertEquals(trip, trip.normalized())
    }

    @Test fun ourOwnGpxFilesComeBack() {
        val traj = PolylineTrajectory(RouteGeometry.of(listOf(sol, GeoMath.destination(sol, 0.0, 700.0), GeoMath.destination(sol, 45.0, 1200.0))), 1.4)
        val t = Gpx.read(Gpx.write("Home", traj, 1_798_100_000))
        assertEquals("Home", t.name)
        near(t.points.first(), sol)
        near(t.points.last(), GeoMath.destination(sol, 45.0, 1200.0))
        assertTrue(abs(t.durationS!! - traj.durationSeconds) < 2)
        assertTrue(t.points.size < 10, "thinned out: ${t.points.size}")
    }

    @Test fun otherFilesAreRefused() {
        for (f in listOf("", "{}", "<gpx></gpx>", "<gpx><wpt lat=\"1\" lon=\"2\"></wpt></gpx>")) assertFailsWith<TimelineFormatException> { Gpx.read(f) }
    }
}
