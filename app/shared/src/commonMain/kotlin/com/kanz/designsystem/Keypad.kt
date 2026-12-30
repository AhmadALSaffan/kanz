package com.kanz.designsystem

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.kanz.resources.*
import org.jetbrains.compose.resources.stringResource

/** Always left to right. [point] adds a decimal key. */
@Composable
fun Keypad(onKey: (Char) -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier, keyHeight: Dp = 60.dp, point: Boolean = false, color: Color = KanzColors.Ink, enabled: Boolean = true) = LeftToRight {
    val delete = stringResource(Res.string.delete)
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        listOf("123", "456", "789", if (point) ".0<" else " 0<").forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                row.forEach { key ->
                    if (key == ' ') Spacer(Modifier.weight(1f))
                    else Box(Modifier.weight(1f).height(keyHeight).press(enabled, onDark = color == Color.White, haptic = HapticFeedbackType.KeyboardTap) { if (key == '<') onDelete() else onKey(key) }
                        .clip(RoundedCornerShape(keyHeight / 2)).semantics { if (key == '<') contentDescription = delete }, Alignment.Center) {
                        if (key == '<') KanzIcon(KanzIcon.Backspace, size = 26.dp, tint = color) else Text(key.toString(), color = color, style = Kanz.type.title.copy(fontSize = 26.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal))
                    }
                }
            }
        }
    }
}

/** Four arches that fill with a pop. */
@Composable
fun PinDots(filled: Int, shake: ShakeState, color: Color = KanzColors.Saffron, modifier: Modifier = Modifier) {
    val label = stringResource(Res.string.pin_digits, filled)
    LeftToRight {
        Row(modifier.shake(shake).clearAndSetSemantics { contentDescription = label; liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(18.dp)) {
            repeat(4) { i ->
                val pop by animateFloatAsState(if (i < filled) 1f else 0f, if (LocalReduceMotion.current) snap() else KanzMotion.playful())
                Box(Modifier.size(18.dp).border(2.dp, color, KanzShapes.arch(18.dp)), Alignment.Center) { Box(Modifier.size(18.dp).graphicsLayer { scaleX = pop; scaleY = pop }.background(color, KanzShapes.arch(18.dp))) }
            }
        }
    }
}

/** Boxes for an email code. */
@Composable
fun CodeBoxes(code: String, length: Int, shake: ShakeState, modifier: Modifier = Modifier) {
    val label = stringResource(Res.string.code_digit, "${(code.length + 1).coerceAtMost(length)}")
    LeftToRight {
        Row(modifier.fillMaxWidth().shake(shake).clearAndSetSemantics { contentDescription = label; stateDescription = code.toList().joinToString(" ") }, Arrangement.spacedBy(8.dp)) {
            repeat(length) { i ->
                val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
                Box(Modifier.weight(1f).height(72.dp).background(KanzColors.Mist, shape).border(2.dp, if (i == code.length) KanzColors.Pomegranate else Color.Transparent, shape), Alignment.Center) {
                    code.getOrNull(i)?.let { digit ->
                        val pop = remember(digit) { Animatable(0.4f) }; val reduce = LocalReduceMotion.current
                        LaunchedEffect(digit) { if (reduce) pop.snapTo(1f) else pop.animateTo(1f, KanzMotion.playful()) }
                        Text(digit.toString(), Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, style = Kanz.type.total)
                    }
                }
            }
        }
    }
}
