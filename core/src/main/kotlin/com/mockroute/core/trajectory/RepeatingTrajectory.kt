package com.mockroute.core.trajectory

import com.mockroute.core.geo.GeoMath
import com.mockroute.core.noise.Environment

/** [base] from its end to its start, the same way back. */
class ReversedTrajectory(val base: Trajectory) : Trajectory {
    override val durationSeconds: Double = requireNotNull(base.durationSeconds) { "never ends" }

    override fun stateAt(tSeconds: Double): KinematicState {
        val k = base.stateAt((durationSeconds - tSeconds).coerceIn(0.0, durationSeconds))
        return k.copy(speedMps = if (tSeconds >= durationSeconds) 0.0 else k.speedMps, bearingDeg = GeoMath.normalizeBearing(k.bearingDeg + 180))
    }

    override fun environmentAt(tSeconds: Double): Environment = base.environmentAt((durationSeconds - tSeconds).coerceAtLeast(0.0))
}

/**
 * [base] over and over: back the same way, then again, and so on; or round and round if it ends where it started.
 * For the first [Trajectory.durationSeconds] it is exactly [base], so a simulation can switch to it on arrival and its
 * clock just keeps running.
 */
class RepeatingTrajectory(val base: Trajectory) : Trajectory {
    val lapS: Double = requireNotNull(base.durationSeconds) { "never ends" }

    /** Ends where it started: goes round again instead of turning back. */
    val isLoop: Boolean = GeoMath.haversineMeters(base.stateAt(0.0).position, base.stateAt(lapS).position) < LOOP_M

    override val durationSeconds: Double? = null

    /** 0 = the first time, 1 = the way back or the second round… */
    fun lapAt(tSeconds: Double): Int = if (lapS <= 0) 0 else (tSeconds.coerceAtLeast(0.0) / lapS).toInt()

    /** Seconds since this lap started. */
    fun inLap(tSeconds: Double): Double = tSeconds.coerceAtLeast(0.0) - lapAt(tSeconds) * lapS

    fun isReturning(tSeconds: Double): Boolean = !isLoop && lapAt(tSeconds) % 2 == 1

    private val back = ReversedTrajectory(base)

    private fun way(tSeconds: Double) = if (isReturning(tSeconds)) back else base

    override fun stateAt(tSeconds: Double): KinematicState = way(tSeconds).stateAt(inLap(tSeconds))

    override fun environmentAt(tSeconds: Double): Environment = way(tSeconds).environmentAt(inLap(tSeconds))

    companion object {
        const val LOOP_M = 5.0
    }
}
