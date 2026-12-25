package com.mockroute.core.timeline

import com.mockroute.core.geo.LatLon
import com.mockroute.core.plan.SegmentPlanSettings
import com.mockroute.core.route.RoutingProfile
import com.mockroute.core.trajectory.Trajectory
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/** File envelope. `format` identifies MockRoute timelines; `version` drives migrations. */
@Serializable
data class TimelineFile(val format: String = FORMAT, val version: Int = TimelineCodec.VERSION, val timeline: Timeline) {
    companion object {
        const val FORMAT = "mockroute-timeline"
    }
}

class TimelineFormatException(message: String) : Exception(message)

/**
 * JSON (de)serialisation of timelines. Version history:
 * - **1** (Stage 8, 2026-11-10): first format. Segments are a polymorphic list with discriminator `"type"`
 *   (`route`, `indoor`, `street`, `pause`).
 * Migrations: [MIGRATIONS] maps version v → a function upgrading the raw JSON to v + 1. None needed yet.
 */
object TimelineCodec {
    const val VERSION = 1

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        classDiscriminator = "type"
    }

    /** v → upgrade raw JSON text from v to v + 1. */
    private val MIGRATIONS: Map<Int, (String) -> String> = emptyMap()

    fun encode(t: Timeline): String = json.encodeToString(TimelineFile.serializer(), TimelineFile(timeline = t))

    fun decode(text: String): Timeline {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse { throw TimelineFormatException("This isn't a trip or a GPX file.") }
        val format = root["format"]?.jsonPrimitive?.content
        if (format != TimelineFile.FORMAT) throw TimelineFormatException("This isn't a trip or a GPX file.")
        var version = root["version"]?.jsonPrimitive?.int ?: throw TimelineFormatException("This trip file is damaged.")
        if (version > VERSION) throw TimelineFormatException("This trip was made with a newer MockRoute. Update the app.")
        var body = text
        while (version < VERSION) {
            body = MIGRATIONS[version]?.invoke(body) ?: throw TimelineFormatException("This trip file is damaged.")
            version++
        }
        return runCatching { json.decodeFromString(TimelineFile.serializer(), body).timeline.normalized().withoutAccidentalSettings() }
            .getOrElse { throw TimelineFormatException("This trip file is damaged.") }
    }

    /**
     * Before 1.0.2 a Route step could be saved with speed & time that the user never set: TomTom's values, or the ones
     * of a 1 km route. Those steps go back to automatic.
     */
    private fun Timeline.withoutAccidentalSettings() = copy(
        segments = segments.map { seg ->
            val st = (seg as? Segment.Route)?.settings
            val accidental = st != null && (st.autoFromTraffic || RoutingProfile.entries.any { p ->
                SegmentPlanSettings.defaults(p, 1000.0).let { it.speed == st.speed && it.time == st.time }
            })
            if (accidental) seg.copy(settings = null) else seg
        },
    )
}

/** GPX 1.1 track of a trajectory sampled every [stepS] seconds, with timestamps starting at [startEpochS]. */
object Gpx {
    fun write(name: String, trajectory: Trajectory, startEpochS: Long, stepS: Double = 1.0): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<gpx version="1.1" creator="MockRoute" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        sb.append("  <trk><name>").append(escape(name)).append("</name><trkseg>\n")
        var t = 0.0
        val end = trajectory.durationSeconds ?: 0.0
        while (true) {
            val s = trajectory.stateAt(t)
            val time = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(((startEpochS + t) * 1000).toLong()))
            sb.append(String.format(Locale.US, "    <trkpt lat=\"%.7f\" lon=\"%.7f\"><ele>%.1f</ele><time>%s</time></trkpt>\n", s.lat, s.lon, s.altitudeM, time))
            if (t >= end) break
            t = minOf(end, t + stepS)
        }
        sb.append("  </trkseg></trk>\n</gpx>\n")
        return sb.toString()
    }

    /** What a GPX file says about a path: its points, its name, and how long it took (s), if it says so. */
    data class Track(val name: String?, val points: List<LatLon>, val durationS: Double?)

    /** Longest path taken over from a file; more points are thinned out (they stay within a metre or two). */
    private const val MAX_POINTS = 1500

    /**
     * Reads the path of a GPX file: its track, else its route, else its waypoints in order. Only the points, their
     * times and the first name are looked at. Throws [TimelineFormatException] if there is no path in it.
     */
    fun read(text: String): Track {
        if (!Regex("<gpx[\\s>]", RegexOption.IGNORE_CASE).containsMatchIn(text)) throw TimelineFormatException("This isn't a trip or a GPX file.")
        val tag = listOf("trkpt", "rtept", "wpt").firstOrNull { Regex("<$it\\s").findAll(text).take(2).count() == 2 }
            ?: throw TimelineFormatException("There is no path in this GPX file.")
        val points = ArrayList<LatLon>()
        var first: Long? = null
        var last: Long? = null
        val lat = Regex("""\blat\s*=\s*["']\s*([-+\d.eE]+)""")
        val lon = Regex("""\blon\s*=\s*["']\s*([-+\d.eE]+)""")
        var from = text.indexOf("<$tag")
        while (from >= 0) {
            val next = text.indexOf("<$tag", from + 1)
            val part = text.substring(from, if (next < 0) minOf(text.length, from + 2000) else next)
            val head = part.substringBefore('>')
            val a = lat.find(head)?.groupValues?.get(1)?.toDoubleOrNull()
            val o = lon.find(head)?.groupValues?.get(1)?.toDoubleOrNull()
            if (a != null && o != null && a in -90.0..90.0 && o in -180.0..180.0) {
                val p = LatLon(a, o)
                if (points.lastOrNull() != p) points += p
                val time = part.substringAfter("<time>", "").substringBefore("</time>").trim()
                runCatching { java.time.OffsetDateTime.parse(time).toEpochSecond() }.getOrNull()?.let {
                    if (first == null) first = it
                    last = it
                }
            }
            from = next
        }
        if (points.size < 2) throw TimelineFormatException("There is no path in this GPX file.")
        val geometry = com.mockroute.core.route.RouteGeometry.of(points)
        val thin = generateSequence(1.0) { it * 1.6 }.map { geometry.simplify(it).points }.first { it.size <= MAX_POINTS }
        val name = Regex("<name>(.*?)</name>", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)?.let(::unescape)?.trim()?.ifEmpty { null }
        val seconds = if (first != null && last != null) (last - first).toDouble().takeIf { it > 0 } else null
        return Track(name, thin, seconds)
    }

    /**
     * A trip of one hand-drawn step along [track]. How one moves is guessed from the file's own times; those times are
     * kept if the app's limits allow it.
     */
    fun toTimeline(track: Track, id: String): Timeline {
        val d = com.mockroute.core.route.RouteGeometry.of(track.points).lengthM
        val kmh = track.durationS?.let { d / it * 3.6 }
        val profile = when {
            kmh == null || kmh < 7 -> RoutingProfile.Walk
            kmh < 14 -> RoutingProfile.Run
            kmh < 28 -> RoutingProfile.Bike
            else -> RoutingProfile.Car
        }
        val settings = track.durationS?.let { com.mockroute.core.plan.AutoSettings.forTime(profile, d, it) }?.takeIf { it.feasibility(d).feasible }
        val step = Segment.Route(
            id, track.points.first(), track.points.last(), profile, RouteMode.FreeDraw,
            waypoints = track.points.drop(1).dropLast(1), geometry = track.points, geometryFor = track.points, settings = settings,
        )
        return Timeline(track.name ?: "GPX", track.points.first(), anchorIsRealLocation = false, segments = listOf(step))
    }

    private fun unescape(s: String) = s.removePrefix("<![CDATA[").removeSuffix("]]>")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
