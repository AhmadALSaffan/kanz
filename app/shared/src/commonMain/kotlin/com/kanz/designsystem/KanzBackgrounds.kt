package com.kanz.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Red to ember glow: home hero, welcome, unlock, transfer receipt, main bank card. */
fun Modifier.kanzHero(): Modifier = drawBehind {
    drawRect(Brush.verticalGradient(0f to Color(0xFF2B0710), 0.46f to Color(0xFF6E1226), 1f to Color(0xFFB32A35)))
    glow(
        centerY = 1.12f, radiusY = 0.70f,
        0f to Color(0xFFF0854A), 0.34f to Color(0xD9E0542E), 0.78f to Color(0x00A31D32),
    )
}

/** Palm green: family account, payments, government, payment done. */
fun Modifier.kanzPalm(): Modifier = drawBehind {
    drawRect(Brush.verticalGradient(0f to Color(0xFF0A211D), 1f to KanzColors.Palm))
    glow(
        centerY = 1.18f, radiusY = 0.80f,
        0f to Color(0xFF2F7A62), 0.40f to Color(0xCC1C5446), 0.80f to Color(0x0012332D),
    )
}

fun Modifier.kanzInsights(): Modifier = drawBehind {
    drawRect(Brush.verticalGradient(0f to Color(0xFF2B0710), 1f to Color(0xFF7A1528)))
}

/** Elliptical radial gradient, 120% wide, centred horizontally. */
private fun DrawScope.glow(centerY: Float, radiusY: Float, vararg stops: Pair<Float, Color>) {
    val rx = size.width * 1.2f
    val squash = (size.height * radiusY) / rx
    if (rx <= 0f || squash <= 0f) return
    val center = Offset(size.width / 2f, size.height * centerY)
    withTransform({
        translate(center.x, center.y)
        scale(1f, squash, pivot = Offset.Zero)
    }) {
        drawRect(
            brush = Brush.radialGradient(*stops, center = Offset.Zero, radius = rx),
            topLeft = Offset(-center.x, -center.y / squash),
            size = Size(size.width, size.height / squash),
        )
    }
}

/**
 * Eight-point star line pattern behind dark areas. Draw it under the content and clip to the container.
 * [topLeft] is the top left of the pattern's box in px, [box] its size (412.dp on the home hero).
 */
fun DrawScope.kanzStar(topLeft: Offset, box: Dp, color: Color = Color.White, alpha: Float = 0.09f) {
    val s = box.toPx()
    val c = topLeft + Offset(s / 2f, s / 2f)
    val stroke = Stroke(s / 412f)
    for (side in floatArrayOf(240f / 412f * s, 340f / 412f * s)) {
        val corner = c - Offset(side / 2f, side / 2f)
        drawRect(color, corner, Size(side, side), alpha, stroke)
        rotate(45f, c) { drawRect(color, corner, Size(side, side), alpha, stroke) }
    }
    drawCircle(color, 92f / 412f * s, c, alpha, stroke)
}
