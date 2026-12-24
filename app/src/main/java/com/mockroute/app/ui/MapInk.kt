package com.mockroute.app.ui

import androidx.compose.ui.graphics.Color
import com.mockroute.app.ui.theme.AppColors

/** Colours of the things drawn on the map: light and vibrant on the dark map, darker on the light one. */
class MapInk private constructor(
    /** The simulated path without GPS noise (debug overlay). */
    val truth: Color,
    /** Reported points in the debug overlay ("#RRGGBB"). */
    val reportedHex: String,
    /** Area outlines, corners and favourite spots. */
    val area: Color,
    /** Numbers written on [area]. */
    val onArea: Color,
    /** The streets that can be used inside an area. */
    val streets: Color,
    /** The other steps of a trip while one is being edited. */
    val otherSteps: Color,
    /** The same grey as "r,g,b", for heat maps. */
    val otherStepsRgb: String,
    /** One colour per trip step, repeating ("#RRGGBB"). */
    val steps: List<String>,
) {
    companion object {
        private val dark = MapInk(
            truth = Color.White,
            reportedHex = hex(AppColors.Purple),
            area = AppColors.Purple,
            onArea = AppColors.Background,
            streets = Color(0xFFB8C4D0),
            otherSteps = Color(0xFFB4BCC6),
            otherStepsRgb = "180,188,198",
            steps = listOf(AppColors.Blue, AppColors.Green, AppColors.Amber, AppColors.Purple, AppColors.Cyan, AppColors.Pink).map(::hex) + "#D4E157",
        )
        private val light = MapInk(
            truth = Color(0xFF202124),
            reportedHex = "#7B1FA2",
            area = Color(0xFF7B1FA2),
            onArea = Color.White,
            streets = Color(0xFF616161),
            otherSteps = Color(0xFF757575),
            otherStepsRgb = "97,97,97",
            steps = listOf("#1565C0", "#2E7D32", "#EF6C00", "#6A1B9A", "#00838F", "#AD1457", "#5D4037"),
        )

        fun of(mapStyle: String?): MapInk = if (mapStyle == "light") light else dark

        private fun hex(c: Color): String = String.format(java.util.Locale.US, "#%02X%02X%02X", (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
    }
}
