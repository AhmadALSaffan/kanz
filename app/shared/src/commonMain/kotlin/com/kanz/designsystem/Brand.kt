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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.kanz.core.CardColor
import com.kanz.core.GoalPhoto
import com.kanz.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun Logo(size: Dp, star: Color = KanzColors.Saffron, hole: Color = KanzColors.Deep, modifier: Modifier = Modifier) = Box(modifier.size(size)) {
    Image(painterResource(Res.drawable.logo_star), null, Modifier.fillMaxSize(), colorFilter = ColorFilter.tint(star))
    Image(painterResource(Res.drawable.logo_keyhole), null, Modifier.fillMaxSize(), colorFilter = ColorFilter.tint(hole))
}

/** The big welcome star with its ember ring. [turn] runs from 0 to 1. */
@Composable
fun WelcomeStar(size: Dp, turn: Float, hole: Float) = Box(Modifier.size(size), Alignment.Center) {
    Image(painterResource(Res.drawable.logo_star), null, Modifier.fillMaxSize().graphicsLayer { rotationZ = -30f * (1f - turn); val s = 0.8f + 0.2f * turn; scaleX = s; scaleY = s })
    Canvas(Modifier.fillMaxSize().graphicsLayer { val s = 0.8f + 0.2f * turn; scaleX = s; scaleY = s }) { val u = this.size.width / 48f; drawCircle(KanzColors.Ember, 13f * u); drawCircle(KanzColors.Pomegranate, 10.5f * u) }
    Image(painterResource(Res.drawable.welcome_keyhole), null, Modifier.fillMaxSize().graphicsLayer { alpha = hole })
}

/** Star pattern behind dark areas. [x] and [y] place its box, whose size is [box]. */
fun Modifier.starPattern(box: Dp, x: Dp, y: Dp, alpha: Float = 0.09f, color: Color = Color.White, scale: () -> Float = { 1f }) = drawBehind {
    val s = scale(); val w = box.toPx()
    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - x.toPx() - w else x.toPx()
    kanzStar(Offset(left + w * (1 - s) / 2, y.toPx() + w * (1 - s) / 2), box * s, color, alpha)
}

fun Modifier.cardBackground(color: CardColor) = when (color) {
    CardColor.POMEGRANATE -> kanzHero(); CardColor.PALM -> kanzPalm(); CardColor.SAFFRON -> background(KanzColors.Saffron)
}
val CardColor.front get() = if (this == CardColor.SAFFRON) KanzColors.Deep else Color.White

/** Only ever shows four digits: Kanz has no full card numbers. */
@Composable
fun BankCard(color: CardColor, label: String, last4: String, holder: String, modifier: Modifier = Modifier, height: Dp = 214.dp, small: Boolean = false, frozen: Boolean = false, frozenText: String = "", wipeFrom: Float = 0.5f) {
    val reduce = LocalReduceMotion.current
    val shape = RoundedCornerShape(if (small) 16.dp else 26.dp)
    // Changing the color wipes across the card from the tapped swatch.
    var base by remember { mutableStateOf(color) }
    val wipe = remember { Animatable(1f) }
    LaunchedEffect(color) { if (color != base) { if (!reduce) { wipe.snapTo(0f); wipe.animateTo(1f, tween(KanzMotion.Slow, easing = KanzMotion.Emphasized)) }; base = color } }
    val frost = remember { Animatable(if (frozen) 1f else 0f) }
    LaunchedEffect(frozen) { if (reduce) frost.snapTo(if (frozen) 1f else 0f) else frost.animateTo(if (frozen) 1f else 0f, tween(if (frozen) 460 else 260, easing = KanzMotion.Emphasized)) }
    Box(modifier.fillMaxWidth().height(height).clip(shape)) {
        Box(Modifier.fillMaxSize().cardBackground(base))
        if (color != base) Box(Modifier.fillMaxSize().drawWithContent {
            val path = Path().apply { val c = Offset(size.width * wipeFrom, size.height); val r = size.width * 1.2f * wipe.value; addOval(androidx.compose.ui.geometry.Rect(c, r)) }
            drawContext.canvas.save(); drawContext.canvas.clipPath(path); drawContent(); drawContext.canvas.restore()
        }.cardBackground(color))
        val front = color.front
        Column(Modifier.fillMaxSize().starPattern(330.dp, if (small) 20.dp else 128.dp, if (small) (-90).dp else (-58).dp, 0.16f, front).padding(if (small) 12.dp else 22.dp), Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (color == CardColor.SAFFRON) Logo(if (small) 20.dp else 30.dp, KanzColors.Deep, KanzColors.Saffron) else Logo(if (small) 20.dp else 30.dp)
                    Text(stringResource(Res.string.app_name), color = front, style = Kanz.type.label.copy(fontSize = if (small) 14.sp else 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold))
                }
                if (!small) Text(label, Modifier.padding(start = 12.dp).weight(1f, fill = false), front, style = Kanz.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    Text(KanzMoney.ltr("•••• $last4"), color = front, style = Kanz.type.label.copy(fontSize = if (small) 13.sp else 19.sp, lineHeight = 24.sp, letterSpacing = if (small) 0.04.em else 0.06.em))
                    if (!small) Text(holder, color = front, style = Kanz.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Image(painterResource(Res.drawable.card_network), "Mastercard", if (small) Modifier.size(30.dp, 19.dp) else Modifier.size(52.dp, 32.dp))
            }
        }
        if (frost.value > 0f) Box(Modifier.fillMaxSize().drawWithContent {
            val path = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, size.width * 0.62f * frost.value)) }
            drawContext.canvas.save(); drawContext.canvas.clipPath(path); drawContent(); drawContext.canvas.restore()
        }.background(Brush.linearGradient(listOf(Color(0xCCF2F7FA), Color(0xB8DCE8EE)))), Alignment.Center) {
            if (!small) Row(Modifier.background(Color.White, RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 11.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                KanzIcon(KanzIcon.Freeze, tint = KanzColors.Ink); Text(frozenText, color = KanzColors.Ink, style = Kanz.type.label.copy(fontWeight = FontWeight.Medium))
            }
        }
    }
}

val GoalPhoto.image: DrawableResource? get() = when (this) {
    GoalPhoto.TRIP -> Res.drawable.goal_trip; GoalPhoto.LAPTOP -> Res.drawable.goal_laptop; GoalPhoto.EMERGENCY -> Res.drawable.goal_emergency; GoalPhoto.HOME -> Res.drawable.goal_home; GoalPhoto.NONE -> null
}
/** Goal photo in the arch shape. Settles from 1.06 to 1 when it appears. */
@Composable
fun GoalImage(photo: GoalPhoto, width: Dp, modifier: Modifier = Modifier, height: Dp = width * 52 / 46, animate: Boolean = false) {
    val reduce = LocalReduceMotion.current
    val zoom = remember { Animatable(if (animate && !reduce) 1.06f else 1f) }
    LaunchedEffect(Unit) { zoom.animateTo(1f, tween(KanzMotion.Hero, easing = KanzMotion.Decelerate)) }
    Box(modifier.size(width, height).clip(KanzShapes.archPhoto(width)).background(KanzColors.Mint), Alignment.Center) {
        val image = photo.image
        if (image != null) Image(painterResource(image), null, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom.value; scaleY = zoom.value }, contentScale = ContentScale.Crop)
        else KanzIcon(KanzIcon.Add, size = width * 0.36f, tint = KanzColors.Palm)
    }
}

@Composable
fun LeftToRight(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
