package com.mockroute.app.sim

import android.content.Intent
import com.mockroute.core.geo.LatLon
import com.mockroute.core.plan.SpeedPlan
import com.mockroute.core.route.RouteGeometry
import com.mockroute.core.trajectory.ManualTrajectory
import com.mockroute.core.trajectory.PlanTrajectory
import com.mockroute.core.trajectory.Trajectory

/** What the service should play. */
sealed interface TrajectorySpec {
    val altitudeM: Double
    fun build(): Trajectory
    val label: String

    /** Stays at one point, until the user steers it by hand. */
    data class Static(val point: LatLon, override val altitudeM: Double) : TrajectorySpec {
        override fun build(): Trajectory = ManualTrajectory(point, handControl, altitudeM)
        override val label: String get() = "You are here"
    }

    /** A generated speed plan along a route. */
    data class Plan(
        val geometry: RouteGeometry,
        val plan: SpeedPlan,
        override val altitudeM: Double,
    ) : TrajectorySpec {
        override fun build(): Trajectory = PlanTrajectory(geometry, plan, altitudeM)
        override val label: String get() = "On the way"
    }

    /** Stage 6: moving around an area. */
    data class Zone(val zone: com.mockroute.core.zone.ZonePlan, override val altitudeM: Double = 0.0) : TrajectorySpec {
        override fun build(): Trajectory = com.mockroute.core.trajectory.WithAltitude(zone, altitudeM)
        override val label: String get() = "Moving around the area"
    }

    /** Stage 8: a whole timeline on one global clock; playback may start at segment k ([startOffsetS]). */
    data class Timeline(
        val trajectory: com.mockroute.core.timeline.TimelineTrajectory,
        val startOffsetS: Double = 0.0,
        val name: String = "Trip",
    ) : TrajectorySpec {
        override val altitudeM: Double get() = 0.0
        override fun build(): Trajectory = trajectory
        override val label: String get() = name
    }

    fun writeTo(intent: Intent): Intent = intent.putExtra(EXTRA_ID, SpecHandoff.put(this))

    companion object {
        private const val EXTRA_ID = "spec_id"

        fun readFrom(intent: Intent): TrajectorySpec? = SpecHandoff.get(intent.getLongExtra(EXTRA_ID, -1))
    }
}

/**
 * In-process hand-over of specs from the UI to [com.mockroute.app.mock.MockLocationService] (same process).
 * Intent extras would hit Binder's ~1 MB transaction limit for long plans. If the process dies the service is
 * not restarted (START_NOT_STICKY), so losing this map is harmless.
 */
object SpecHandoff {
    private val specs = LinkedHashMap<Long, TrajectorySpec>()
    private var nextId = 1L

    @Synchronized
    fun put(spec: TrajectorySpec): Long {
        val id = nextId++
        specs[id] = spec
        while (specs.size > 4) specs.remove(specs.keys.first())
        return id
    }

    @Synchronized
    fun get(id: Long): TrajectorySpec? = specs[id]
}
