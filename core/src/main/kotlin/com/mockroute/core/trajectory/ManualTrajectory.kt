package com.mockroute.core.trajectory

import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Where the user is steering to right now (written by the screen, read by the simulation). */
class HandControl {
    /** Wanted speed in m/s; 0 = stand still. */
    @Volatile var speedMps: Double = 0.0
        private set

    /** Wanted direction, degrees clockwise from north. */
    @Volatile var bearingDeg: Double = 0.0
        private set

    @Synchronized
    fun steer(bearing: Double, speed: Double) {
        if (speed > 0) bearingDeg = GeoMath.normalizeBearing(bearing)
        speedMps = speed.coerceIn(0.0, MAX_MPS)
    }

    fun release() = steer(bearingDeg, 0.0)

    companion object {
        const val MAX_MPS = 100 / 3.6
    }
}

/**
 * Stands at [start] and moves wherever [control] steers, never faster than its speed. Speeding up and slowing down take
 * a moment, as for real ([accelMps2], more for higher speeds, so that letting go stops within about 3 s).
 * Unlike the other trajectories this one remembers where it is: sample it with growing times.
 */
class ManualTrajectory(
    start: LatLon,
    private val control: HandControl,
    private val altitudeM: Double = Trajectory.DEFAULT_ALTITUDE_M,
    private val accuracyM: Double = Trajectory.DEFAULT_ACCURACY_M,
    private val accelMps2: Double = 1.5,
) : Trajectory {
    override val durationSeconds: Double? = null

    private var position = start
    private var lastT = 0.0
    private var vx = 0.0
    private var vy = 0.0
    private var bearing = 0.0

    @Synchronized
    override fun stateAt(tSeconds: Double): KinematicState {
        // Small steps, so that a late tick follows the same path. A very late one (phone asleep) doesn't run away.
        var left = (tSeconds - lastT).coerceIn(0.0, 10.0)
        lastT = max(lastT, tSeconds)
        while (left > 1e-9) {
            val dt = min(left, 0.25)
            left -= dt
            val rad = Math.toRadians(control.bearingDeg)
            val dx = control.speedMps * sin(rad) - vx
            val dy = control.speedMps * cos(rad) - vy
            val gap = kotlin.math.hypot(dx, dy)
            val a = max(accelMps2, max(control.speedMps, kotlin.math.hypot(vx, vy)) / 3)
            val f = if (gap <= a * dt) 1.0 else a * dt / gap
            vx += dx * f
            vy += dy * f
            val v = kotlin.math.hypot(vx, vy)
            if (v > 1e-3) {
                bearing = GeoMath.normalizeBearing(Math.toDegrees(kotlin.math.atan2(vx, vy)))
                position = GeoMath.destination(position, bearing, v * dt)
            }
        }
        // Not over the poles: directions stop making sense there.
        if (abs(position.lat) > 85) position = LatLon(position.lat.coerceIn(-85.0, 85.0), position.lon)
        val v = kotlin.math.hypot(vx, vy)
        return KinematicState(position.lat, position.lon, altitudeM, if (v > 1e-3) v else 0.0, bearing, accuracyM)
    }
}
