package ru.skyway.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing

// M3 "emphasized" curve; the mockups use cubic-bezier(.2,0,0,1). Sheets keep their M3 defaults.
val EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

object MotionDurations {
    const val SHORT = 250
    const val MEDIUM = 350
    const val ENTRANCE = 450
    const val LONG = 600
}
