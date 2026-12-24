package com.mockroute.core.timeline

import com.mockroute.core.geo.LatLon
import com.mockroute.core.plan.SegmentPlanSettings
import com.mockroute.core.route.RoutingProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Trips saved before 1.0.2 could hold speed & time that the user never set. */
class AccidentalSettingsTest {
    private val a = LatLon(40.0, -3.0)
    private val b = LatLon(40.05, -3.0)

    private fun reopened(s: SegmentPlanSettings?): SegmentPlanSettings? {
        val t = Timeline(name = "Mañana", anchor = a, segments = listOf(Segment.Route("r", a, b, RoutingProfile.Car, settings = s)))
        val back = TimelineCodec.decode(TimelineCodec.encode(t))
        assertEquals("Mañana", back.name)
        return (back.segments.single() as Segment.Route).settings
    }

    @Test
    fun valuesTheUserNeverSetGoBackToAutomatic() {
        assertNull(reopened(null))
        assertNull(reopened(SegmentPlanSettings.defaults(RoutingProfile.Car, 1000.0)))
        // Walk → Car while editing changed only the acceleration of the 1 km walking values.
        assertNull(reopened(SegmentPlanSettings.defaults(RoutingProfile.Walk, 1000.0).copy(aMaxMps2 = 1.3)))
        assertNull(reopened(SegmentPlanSettings.defaults(RoutingProfile.Car, 5500.0).copy(autoFromTraffic = true)))
    }

    @Test
    fun theUsersOwnValuesStay() {
        val own = SegmentPlanSettings.defaults(RoutingProfile.Car, 5500.0)
        assertEquals(own, reopened(own))
    }
}
