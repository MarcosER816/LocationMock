package com.mockroute.core.timeline

import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon

/**
 * Editing the points of a traced (or hand-drawn) path. In a trip, the first and/or last point can be shared with
 * the neighbouring step: a locked point always stays where it is, and new points go between the locked ones.
 */
object TraceEdits {
    /** The editable points of a step: start, waypoints, end. A loop keeps its last point even if it equals the start. */
    fun load(start: LatLon, end: LatLon, waypoints: List<LatLon>, lockEnd: Boolean): List<LatLon> {
        // A step whose end is on its start and has no points in between hasn't been given an end yet.
        val hasEnd = lockEnd || end != start || waypoints.isNotEmpty()
        return withoutRepeats(listOf(start) + waypoints + if (hasEnd) listOf(end) else emptyList())
    }

    fun add(points: List<LatLon>, p: LatLon, lockStart: Boolean, lockEnd: Boolean): List<LatLon> = when {
        // A double tap on the last free point adds nothing.
        (if (lockEnd && points.size >= 2) points[points.size - 2] else points.lastOrNull())
            ?.let { GeoMath.haversineMeters(it, p) < MIN_SPACING_M } == true -> points
        !lockEnd || points.isEmpty() -> points + p
        points.size == 1 -> if (lockStart) listOf(points[0], p, points[0]) else listOf(p, points[0])
        else -> points.dropLast(1) + p + points.last()
    }

    /** Removes the newest free point. */
    fun undo(points: List<LatLon>, lockStart: Boolean, lockEnd: Boolean): List<LatLon> = when {
        points.isEmpty() -> points
        !lockEnd -> if (lockStart && points.size == 1) points else points.dropLast(1)
        points.size > 2 -> withoutRepeats(points.dropLast(2) + points.last())
        points.size == 2 && !lockStart -> points.takeLast(1)
        else -> points
    }

    /** Removes every free point; the locked ones stay. */
    fun clear(points: List<LatLon>, lockStart: Boolean, lockEnd: Boolean): List<LatLon> = when {
        points.isEmpty() -> points
        lockStart && lockEnd -> withoutRepeats(listOf(points.first(), points.last()))
        lockStart -> points.take(1)
        lockEnd -> points.takeLast(1)
        else -> emptyList()
    }

    /** Drops a point equal to the one just before it (passing twice through a place is fine). */
    private fun withoutRepeats(points: List<LatLon>): List<LatLon> = points.filterIndexed { i, p -> i == 0 || p != points[i - 1] }

    private const val MIN_SPACING_M = 0.5
}
