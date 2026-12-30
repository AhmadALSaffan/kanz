package com.kanz.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.kanz.designsystem.KanzMotion
import com.kanz.designsystem.LocalReduceMotion

val LocalShared = compositionLocalOf<SharedTransitionScope?> { null }
val LocalScreen = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** An element that travels between two screens. Does nothing when animations are off. */
fun Modifier.travels(key: String): Modifier = composed {
    val shared = LocalShared.current; val screen = LocalScreen.current
    if (shared == null || screen == null || LocalReduceMotion.current) this
    else with(shared) { this@composed.sharedElement(rememberSharedContentState(key), screen, boundsTransform = { _, _ -> tween(KanzMotion.Hero, easing = KanzMotion.Emphasized) }) }
}
/** Like [travels], for a panel whose content differs between the two screens. */
fun Modifier.becomes(key: String): Modifier = composed {
    val shared = LocalShared.current; val screen = LocalScreen.current
    if (shared == null || screen == null || LocalReduceMotion.current) this
    else with(shared) { this@composed.sharedBounds(rememberSharedContentState(key), screen, fadeIn(tween(KanzMotion.Base)), fadeOut(tween(KanzMotion.Fast)), boundsTransform = { _, _ -> tween(KanzMotion.Hero, easing = KanzMotion.Emphasized) }) }
}

/** Deeper: in 24 dp from the end side, the old one 12 dp the other way. Mirrored in Arabic. */
@Composable
fun KanzNavHost(nav: NavHostController, start: Route, build: NavGraphBuilder.() -> Unit) {
    val reduce = LocalReduceMotion.current; val density = LocalDensity.current
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val far = with(density) { 24.dp.roundToPx() } * sign; val near = with(density) { 12.dp.roundToPx() } * sign
    val quick = tween<Float>(KanzMotion.Instant)
    val move = tween<IntOffset>(KanzMotion.Slow, easing = KanzMotion.Emphasized); val fade = tween<Float>(KanzMotion.Slow, easing = KanzMotion.Emphasized)
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalShared provides this) {
            NavHost(
                nav, start, Modifier.fillMaxSize(),
                enterTransition = { if (reduce) fadeIn(quick) else slideInHorizontally(move) { far } + fadeIn(fade) },
                exitTransition = { if (reduce) fadeOut(quick) else slideOutHorizontally(move) { -near } + fadeOut(fade) },
                popEnterTransition = { if (reduce) fadeIn(quick) else slideInHorizontally(move) { -near } + fadeIn(fade) },
                popExitTransition = { if (reduce) fadeOut(quick) else scaleOut(fade, 0.92f) + slideOutHorizontally(move) { far } + fadeOut(fade) },
                builder = build,
            )
        }
    }
}

/** A destination. While going back it gets 32 dp corners, following the finger. */
inline fun <reified T : Route> NavGraphBuilder.screen(crossinline content: @Composable (T) -> Unit) = composable<T> { entry: NavBackStackEntry ->
    val corner by transition.animateDp({ tween(KanzMotion.Slow) }) { if (it == EnterExitState.PostExit) 32.dp else 0.dp }
    CompositionLocalProvider(LocalScreen provides this) { Box(if (corner > 0.dp) Modifier.fillMaxSize().clip(RoundedCornerShape(corner)) else Modifier.fillMaxSize()) { content(entry.toRoute<T>()) } }
}
