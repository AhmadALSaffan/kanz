package com.kanz.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.staticCompositionLocalOf

/** Values from the handoff's motion document. */
object KanzMotion {
    const val Instant = 90
    const val Fast = 160
    const val Base = 240
    const val Slow = 360
    const val Hero = 480
    const val Celebrate = 520

    const val StaggerDigit = 22
    const val StaggerRow = 30
    const val StaggerBar = 40
    const val StaggerDrawer = 60

    /** Moves that start and end on screen, and container transforms. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** Things entering. */
    val Decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Things leaving. */
    val Accelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    fun <T> press(): SpringSpec<T> = spring(dampingRatio = 0.7f, stiffness = 600f)
    fun <T> settle(): SpringSpec<T> = spring(dampingRatio = 0.82f, stiffness = 380f)
    fun <T> playful(): SpringSpec<T> = spring(dampingRatio = 0.62f, stiffness = 260f)
    fun <T> noBounce(): SpringSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)
}

/** True when the person turned animations off in system settings. Then show end states directly. */
val LocalReduceMotion = staticCompositionLocalOf { false }
