package com.kanz.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

data class Bar(val label: String, val value: Long, val spoken: String)

/** Bars grow from the baseline, 40 ms apart. Tapping one moves the highlight. */
@Composable
fun BarChart(bars: List<Bar>, selected: Int, onSelect: (Int) -> Unit, active: Color, rest: Color, activeText: Color, restText: Color, modifier: Modifier = Modifier, height: Dp = 150.dp) {
    val top = bars.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
    val reduce = LocalReduceMotion.current
    Row(modifier.fillMaxWidth().selectableGroupCompat(), Arrangement.spacedBy(8.dp)) {
        bars.forEachIndexed { i, bar ->
            val grow = remember { Animatable(if (reduce) 1f else 0f) }
            LaunchedEffect(Unit) { delay(i * KanzMotion.StaggerBar.toLong()); grow.animateTo(1f, KanzMotion.settle()) }
            val color by animateColorAsState(if (i == selected) active else rest, tween(KanzMotion.Base))
            Column(Modifier.weight(1f).press(role = Role.Tab, haptic = HapticFeedbackType.SegmentTick) { onSelect(i) }.clearAndSetSemantics { contentDescription = bar.spoken; this.selected = i == selected; onClick { onSelect(i); true } }, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Box(Modifier.height(height), Alignment.BottomCenter) {
                    val full = height * (bar.value.toFloat() / top).coerceAtLeast(0.03f)
                    Box(Modifier.size(24.dp, full).graphicsLayer { transformOrigin = TransformOrigin(0.5f, 1f); scaleY = grow.value }.background(color, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)))
                }
                Text(bar.label, color = if (i == selected) activeText else restText, style = Kanz.type.small.copy(fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1, softWrap = false)
            }
        }
    }
}
private fun Modifier.selectableGroupCompat() = semantics { isTraversalGroup = true }

/** Half circle that draws from its start. In Arabic it fills from the right. */
@Composable
fun BudgetArc(fraction: Float, over: Boolean, label: String, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current; val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shown = remember { Animatable(if (reduce) fraction else 0f) }
    LaunchedEffect(fraction) { if (reduce) shown.snapTo(fraction) else shown.animateTo(fraction, tween(KanzMotion.Hero, easing = KanzMotion.Emphasized)) }
    Canvas(modifier.size(300.dp, 160.dp).semantics { contentDescription = label }) {
        val stroke = 22.dp.toPx(); val r = 130.dp.toPx()
        val box = Size(r * 2, r * 2); val corner = Offset(20.dp.toPx(), 18.dp.toPx())
        drawArc(KanzColors.Line, 180f, 180f, false, corner, box, style = Stroke(stroke, cap = StrokeCap.Round))
        val sweep = 180f * shown.value.coerceIn(0f, 1f)
        if (sweep > 0.5f) drawArc(if (over) KanzColors.Pomegranate else KanzColors.Palm, if (rtl) 0f else 180f, if (rtl) -sweep else sweep, false, corner, box, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}
