package com.mockroute.core.timeline

import com.mockroute.core.geo.LatLon
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TraceEditsTest {
    private val s = LatLon(40.0, -3.0)
    private val e = LatLon(40.01, -3.0)
    private val x = LatLon(40.001, -3.001)
    private val y = LatLon(40.002, -3.002)

    @Test
    fun aLoopKeepsAllItsPoints() {
        assertEquals(listOf(s, x, y, s), TraceEdits.load(s, s, listOf(x, y), lockEnd = false))
        assertEquals(listOf(s, x, y, x, e), TraceEdits.load(s, e, listOf(x, y, x), lockEnd = false))
        // A new step has only its start; a new step before the first one only its fixed end.
        assertEquals(listOf(s), TraceEdits.load(s, s, emptyList(), lockEnd = false))
        assertEquals(listOf(s), TraceEdits.load(s, s, emptyList(), lockEnd = true))
    }

    @Test
    fun theFirstTapOfANewStepKeepsItsFixedStart() {
        assertEquals(listOf(s, x), TraceEdits.add(TraceEdits.load(s, s, emptyList(), false), x, lockStart = true, lockEnd = false))
    }

    @Test
    fun pointsGoBeforeAFixedEnd() {
        val one = TraceEdits.add(listOf(e), x, lockStart = false, lockEnd = true)
        assertEquals(listOf(x, e), one)
        assertEquals(listOf(x, y, e), TraceEdits.add(one, y, lockStart = false, lockEnd = true))
        assertEquals(listOf(e), TraceEdits.clear(listOf(x, y, e), lockStart = false, lockEnd = true))
        assertEquals(listOf(s, x, s), TraceEdits.add(listOf(s), x, lockStart = true, lockEnd = true))
    }

    /** Whatever is tapped, undone or cleared, locked points stay first and last. */
    @Test
    fun lockedPointsNeverMove() {
        val rnd = Random(4)
        repeat(2000) {
            val lockS = rnd.nextBoolean()
            val lockE = rnd.nextBoolean()
            var pts = TraceEdits.load(s, if (rnd.nextBoolean()) e else s, emptyList(), lockE)
            val first = pts.first()
            val last = pts.last()
            repeat(12) {
                val p = LatLon(40 + rnd.nextDouble(0.1), -3 + rnd.nextDouble(0.1))
                pts = when (rnd.nextInt(5)) {
                    0 -> TraceEdits.undo(pts, lockS, lockE)
                    1 -> if (rnd.nextInt(4) == 0) TraceEdits.clear(pts, lockS, lockE) else pts
                    else -> TraceEdits.add(pts, p, lockS, lockE).also { assertTrue(it.size > pts.size && p in it) }
                }
                if (lockS) assertEquals(first, pts.first())
                if (lockE) assertEquals(last, pts.last())
                assertTrue(pts.zipWithNext().all { (a, b) -> a != b })
            }
        }
    }
}
