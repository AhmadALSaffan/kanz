package com.kanz.designsystem

import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Touch feedback for everything that can be tapped: scales to 0.97, no ripple. On dark areas it also lights up by 8% white. */
fun Modifier.press(enabled: Boolean = true, role: Role = Role.Button, label: String? = null, onDark: Boolean = false, haptic: HapticFeedbackType? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val scale by animateFloatAsState(if (pressed && !reduce) 0.97f else 1f, KanzMotion.press())
    val light by animateFloatAsState(if (pressed && onDark) 0.08f else 0f, tween(KanzMotion.Instant))
    val haptics = LocalHapticFeedback.current
    graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(source, indication = null, enabled = enabled, role = role, onClickLabel = label) { haptic?.let(haptics::performHapticFeedback); onClick() }
        .drawWithContent { drawContent(); if (light > 0f) drawRect(Color.White, alpha = light) }
}

/** Shakes its content sideways: wrong code, wrong PIN, too much money. */
class ShakeState { internal var count by mutableIntStateOf(0); fun shake() { count++ } }

@Composable
fun rememberShake() = remember { ShakeState() }

fun Modifier.shake(state: ShakeState): Modifier = composed {
    val x = remember { Animatable(0f) }
    val reduce = LocalReduceMotion.current; val haptics = LocalHapticFeedback.current; val density = LocalDensity.current
    LaunchedEffect(state.count) {
        if (state.count == 0) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.Reject)
        if (!reduce) x.animateTo(0f, keyframes { durationMillis = 320; 0f at 0; -9f at 64; 8f at 128; -5f at 192; 3f at 256; 0f at 320 })
    }
    graphicsLayer { translationX = with(density) { x.value.dp.toPx() } }
}

/** First content on a screen: fades in and rises 8 dp, 30 ms apart, first 8 rows only, once. */
fun Modifier.appear(index: Int, rise: Float = 8f, stagger: Int = KanzMotion.StaggerRow): Modifier = composed {
    val reduce = LocalReduceMotion.current
    var shown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(reduce || index > 7) }
    val progress = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (shown) return@LaunchedEffect
        delay(index * stagger.toLong())
        progress.animateTo(1f, tween(KanzMotion.Base, easing = KanzMotion.Decelerate)); shown = true
    }
    graphicsLayer { alpha = progress.value; translationY = (1f - progress.value) * rise.dp.toPx() }
}

/** Pulse of the loading placeholders: 100% to 45% opacity. */
@Composable
fun rememberPulse(): State<Float> {
    if (LocalReduceMotion.current) return remember { mutableFloatStateOf(0.8f) }
    return rememberInfiniteTransition().animateFloat(1f, 0.45f, infiniteRepeatable(tween(700, easing = KanzMotion.Emphasized), RepeatMode.Reverse))
}
