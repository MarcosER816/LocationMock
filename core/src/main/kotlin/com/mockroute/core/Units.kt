package com.mockroute.core

import kotlin.math.roundToLong

/** Internal values are SI; these convert to/from UI units. */
object Units {
    fun kmhToMs(kmh: Double): Double = kmh / 3.6
    fun msToKmh(ms: Double): Double = ms * 3.6

    /**
     * A duration spelled out: "45 s", "2 min 30 s", "25 min", "1 h 05 min". Never "0:25" or "6:00", which was
     * misread as minutes and seconds. Seconds are only shown below 10 minutes.
     */
    fun formatDuration(seconds: Double): String {
        if (!seconds.isFinite()) return "–"
        val s = seconds.coerceAtLeast(0.0).roundToLong()
        if (s < 60) return "$s s"
        if (s < 600) return if (s % 60 == 0L) "${s / 60} min" else "${s / 60} min ${s % 60} s"
        val m = (s / 60.0).roundToLong()
        return if (m < 60) "$m min" else "${m / 60} h ${(m % 60).toString().padStart(2, '0')} min"
    }
}
