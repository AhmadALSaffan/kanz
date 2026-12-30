package com.kanz.designsystem

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import com.kanz.core.Money
import com.kanz.resources.*
import org.jetbrains.compose.resources.stringResource

/** The eye on the home screen hides amounts everywhere. */
val LocalHideAmounts = staticCompositionLocalOf { false }
private const val DOTS = "••••"

/** Amount as text, following the hidden setting. For sentences use this inside stringResource arguments. */
@Composable
@ReadOnlyComposable
fun money(amount: Money, decimals: Boolean = true): String = if (LocalHideAmounts.current) KanzMoney.ltr("${KanzMoney.RIYAL}${KanzMoney.NBSP}$DOTS") else KanzMoney.format(amount, decimals)

@Composable
@ReadOnlyComposable
fun shortMoney(amount: Money): String = money(amount, decimals = amount.halalas % 100 != 0L)

@Composable
fun AmountText(amount: Money, modifier: Modifier = Modifier, style: TextStyle = Kanz.type.bodyStrong, color: Color = LocalContentColor.current, decimals: Boolean = true) {
    val hidden = LocalHideAmounts.current; val label = stringResource(Res.string.hidden_amount)
    Text(money(amount, decimals), modifier.then(if (hidden) Modifier.semantics { contentDescription = label } else Modifier), color, style = style, maxLines = 1)
}

/** List rows: money in is green with a plus, money out is Ink without a sign. */
@Composable
fun SignedAmount(amount: Money, modifier: Modifier = Modifier) {
    val hidden = LocalHideAmounts.current
    Text(if (hidden) money(amount) else KanzMoney.signed(amount), modifier, if (amount.halalas > 0) KanzColors.IncomeGreen else KanzColors.Ink, style = Kanz.type.bodyStrong, maxLines = 1)
}

/**
 * Only the digits that changed roll, right to left, 22 ms apart. Up when the amount grows, down when it shrinks.
 * [from] is the value the person saw last, so coming back from a payment rolls to the new one.
 */
@Composable
fun RollingAmount(amount: Money, style: TextStyle, modifier: Modifier = Modifier, signStyle: TextStyle = style, decimals: Boolean = true, from: Money? = null, color: Color = LocalContentColor.current, signColor: Color = color, onShown: () -> Unit = {}) {
    val reduce = LocalReduceMotion.current; val hidden = LocalHideAmounts.current
    var shown by remember { mutableStateOf(from ?: amount) }
    var up by remember { mutableStateOf(true) }
    LaunchedEffect(amount) { if (shown != amount) { up = amount > shown; if (from != null) kotlinx.coroutines.delay(KanzMotion.Base.toLong()); shown = amount }; onShown() }
    val spoken = if (hidden) stringResource(Res.string.hidden_amount) else KanzMoney.format(amount, decimals)
    val blur by animateDpAsState(if (hidden) 8.dp else 0.dp, tween(KanzMotion.Fast))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier.clearAndSetSemantics { contentDescription = spoken }, verticalAlignment = Alignment.Bottom) {
            Text(KanzMoney.RIYAL + KanzMoney.NBSP, Modifier.alignByBaseline(), signColor, style = signStyle)
            AnimatedContent(hidden, Modifier.alignByBaseline(), transitionSpec = { fadeIn(tween(KanzMotion.Fast)) togetherWith fadeOut(tween(KanzMotion.Fast)) using null }) { dots ->
                if (dots) Text(DOTS, color = color, style = style)
                else Row(if (blur > 0.dp) Modifier.blur(blur) else Modifier) {
                    val text = KanzMoney.number(shown, decimals)
                    // Keys count from the right, so a digit keeps its place when the number gets longer.
                    text.forEachIndexed { i, c ->
                        val place = text.length - 1 - i
                        key(place) {
                            if (reduce || !c.isDigit()) Text(c.toString(), color = color, style = style)
                            else AnimatedContent(c, Modifier.clipToBounds(), transitionSpec = {
                                val spec = tween<IntOffset>(KanzMotion.Hero, place * KanzMotion.StaggerDigit, KanzMotion.Emphasized)
                                (slideInVertically(spec) { if (up) it else -it } togetherWith slideOutVertically(spec) { if (up) -it else it }) using SizeTransform(clip = false) { _, _ -> tween(KanzMotion.Hero, place * KanzMotion.StaggerDigit, KanzMotion.Emphasized) }
                            }) { digit -> Text(digit.toString(), color = color, style = style) }
                        }
                    }
                }
            }
        }
    }
}

/** The amount being typed. New digits pop in, deleted ones shrink away, and long numbers get smaller in steps. */
@Composable
fun TypedAmount(text: String, modifier: Modifier = Modifier) {
    val shown = com.kanz.domain.AmountInput.display(text); val reduce = LocalReduceMotion.current
    val size by animateFloatAsState(if (shown.length <= 6) 62f else if (shown.length <= 8) 52f else 42f, if (reduce) snap() else KanzMotion.settle())
    val style = Kanz.type.amountHero.copy(fontSize = size.sp)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier.clearAndSetSemantics { contentDescription = KanzMoney.ltr("${KanzMoney.RIYAL}${KanzMoney.NBSP}$shown"); liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp)) {
            Text(KanzMoney.RIYAL, Modifier.alignByBaseline(), KanzColors.Subtle, style = Kanz.type.amountHero.copy(fontSize = 38.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal))
            Row(Modifier.alignByBaseline()) {
                shown.forEachIndexed { i, c -> key(i) {
                    AnimatedContent(c, transitionSpec = { if (reduce) EnterTransition.None togetherWith ExitTransition.None else (scaleIn(KanzMotion.playful(), 0.4f) + fadeIn(tween(KanzMotion.Instant))) togetherWith (scaleOut(tween(140)) + fadeOut(tween(140))) }) { d -> Text(d.toString(), style = style) }
                } }
            }
        }
    }
}
