package com.kanz.feature.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The arch that used to be the button: it rises, then the check draws itself in 280 ms. */
@Composable
fun SuccessArch(size: androidx.compose.ui.unit.Dp, checkSize: androidx.compose.ui.unit.Dp) {
    val reduce = LocalReduceMotion.current; val haptics = LocalHapticFeedback.current
    val rise = remember { Animatable(if (reduce) 1f else 0f) }; val check = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); if (!reduce) { launch { rise.animateTo(1f, KanzMotion.playful()) }; delay(220); check.animateTo(1f, tween(280, easing = KanzMotion.Emphasized)) } }
    Box(Modifier.size(size).graphicsLayer { val s = 0.4f + 0.6f * rise.value; scaleX = s; scaleY = s; translationY = (1f - rise.value) * 180.dp.toPx(); alpha = (rise.value * 3f).coerceIn(0f, 1f) }.background(KanzColors.Saffron, KanzShapes.arch(size)), Alignment.Center) {
        Box(Modifier.size(checkSize).drawBehind {
            val u = this.size.width / 24f; val path = Path().apply { moveTo(5 * u, 12.5f * u); lineTo(10 * u, 17.5f * u); lineTo(19 * u, 7 * u) }
            val measure = PathMeasure().apply { setPath(path, false) }; val part = Path(); measure.getSegment(0f, measure.length * check.value, part, true)
            if (check.value > 0f) drawPath(part, KanzColors.Deep, style = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        })
    }
}

/** 27, shared by bills, top-ups, fines, renewals and added money. */
@Composable
fun DoneScreen(route: Route.Done, go: Navigator) {
    val result = remember(route.json) { fromRoute<PaymentResult>(route.json) }; val first = result.transactions.first()
    StatusBarIcons(light = true)
    BoxWithConstraints(Modifier.fillMaxSize().kanzPalm().starPattern(560.dp, (-74).dp, (-80).dp, 0.11f)) {
        val height = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height).topInset().padding(horizontal = 20.dp).padding(bottom = 24.dp + bottomInset())) {
            RoundButton(KanzIcon.Close, stringResource(Res.string.close), { go.home() }, Modifier.align(Alignment.End), Color.White.copy(alpha = 0.14f), Color.White)
            Column(Modifier.fillMaxWidth().padding(top = if (height > 760.dp) 50.dp else 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SuccessArch(132.dp, 72.dp)
                Text(stringResource(Res.string.all_done), Modifier.padding(top = 34.dp, bottom = 8.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, Color.White, style = Kanz.type.title.copy(fontSize = 32.sp, lineHeight = 42.sp))
                Text(stringResource(if (route.moneyAdded) Res.string.money_added_text else Res.string.all_done_text), Modifier.widthIn(max = 290.dp), KanzColors.Mint, style = Kanz.type.body.copy(fontSize = 16.sp, lineHeight = 25.sp), textAlign = TextAlign.Center)
            }
            Column(Modifier.fillMaxWidth().padding(top = 36.dp).appear(3, 24f, 60).background(Color.White, KanzShapes.Card).padding(horizontal = 22.dp, vertical = 24.dp), Arrangement.spacedBy(18.dp)) {
                if (result.transactions.size > 1) { result.transactions.forEach { FactRow(transactionTitle(it), KanzMoney.format(-it.amount)) }; DashedLine() }
                FactRow(stringResource(Res.string.total), KanzMoney.format(if (route.moneyAdded) first.amount else result.total))
                FactRow(stringResource(Res.string.date), dateTime(first.at))
                if (result.transactions.size == 1) FactRow(stringResource(Res.string.reference), KanzMoney.ltr(first.reference))
                FactRow(stringResource(Res.string.new_balance), KanzMoney.format(result.balance))
            }
            Spacer(Modifier.height(24.dp)); Spacer(Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KanzButton(stringResource(Res.string.back_home), { go.home(Tab.Home) }, look = ButtonLook.White)
                KanzButton(stringResource(Res.string.see_in_activity), { go.finish(Route.Activity(accountId = first.accountId)) }, look = ButtonLook.Glass)
            }
        }
    }
}
