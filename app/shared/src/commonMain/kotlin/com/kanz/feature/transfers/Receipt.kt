package com.kanz.feature.transfers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.feature.common.*
import com.kanz.feature.home.SuccessArch
import com.kanz.navigation.*
import com.kanz.platform.*
import com.kanz.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** 12, for transfers inside Kanz and abroad. */
@Composable
fun ReceiptScreen(route: Route.Receipt, go: Navigator) {
    val result = remember(route.json) { fromRoute<PaymentResult>(route.json) }; val t = result.transactions.first(); val abroad = t.kind == TxKind.ABROAD
    val sharing = koinInject<Sharing>(); val scope = rememberCoroutineScope(); val picture = rememberGraphicsLayer()
    StatusBarIcons(light = true)
    BoxWithConstraints(Modifier.fillMaxSize().kanzHero().starPattern(560.dp, (-74).dp, (-80).dp, 0.11f)) {
        val height = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height).topInset().padding(horizontal = 20.dp).padding(bottom = 24.dp + bottomInset())) {
            RoundButton(KanzIcon.Close, stringResource(Res.string.close), { go.home() }, Modifier.align(Alignment.End), Color.White.copy(alpha = 0.14f), Color.White)
            Column(Modifier.fillMaxWidth().padding(top = if (height > 760.dp) 28.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SuccessArch(96.dp, 56.dp)
                Text(stringResource(if (abroad) Res.string.receipt_abroad else Res.string.receipt_title, firstName(t.title)), Modifier.padding(top = 24.dp, bottom = 4.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, Color.White, style = Kanz.type.title.copy(fontSize = 28.sp, lineHeight = 36.sp), textAlign = TextAlign.Center)
                Text(dateTime(t.at), color = Color.White, style = Kanz.type.body)
            }
            Column(Modifier.fillMaxWidth().padding(top = 34.dp).appear(4, 60f, 60).clip(RoundedCornerShape(topStart = 60.dp, topEnd = 60.dp, bottomStart = 28.dp, bottomEnd = 28.dp)).background(Color.White)) {
                // Only this part goes into the shared picture.
                Column(Modifier.drawWithContent { picture.record { drawRect(Color.White); this@drawWithContent.drawContent() }; drawLayer(picture) }.padding(start = 22.dp, end = 22.dp, top = 30.dp, bottom = 18.dp), Arrangement.spacedBy(18.dp)) {
                    Text(KanzMoney.format(result.total), Modifier.fillMaxWidth(), style = Kanz.type.amountMedium.copy(fontSize = 38.sp, lineHeight = 50.sp), textAlign = TextAlign.Center, maxLines = 1)
                    DashedLine()
                    FactRow(stringResource(Res.string.to), t.title)
                    if (abroad) t.detail?.split(':')?.takeIf { it.size == 2 }?.let { (c, minor) -> FactRow(stringResource(Res.string.they_got), foreignAmount(minor.toLongOrNull() ?: 0, c)) }
                    t.note?.let { FactRow(stringResource(Res.string.note), it) }
                    FactRow(stringResource(Res.string.date), dateTime(t.at)); FactRow(stringResource(Res.string.reference), KanzMoney.ltr(t.reference))
                }
                Column(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 24.dp), Arrangement.spacedBy(18.dp)) {
                    FactRow(stringResource(Res.string.new_balance), money(result.balance))
                    KanzButton(stringResource(Res.string.share_receipt), { scope.launch { sharing.file("kanz-${t.reference}.png", "image/png", picture.toImageBitmap().toPng()) } }, look = ButtonLook.Mist, icon = KanzIcon.Share, height = 50.dp)
                }
            }
            Spacer(Modifier.height(24.dp)); Spacer(Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KanzButton(stringResource(Res.string.done), { go.home(Tab.Home) }, look = ButtonLook.White)
                KanzButton(stringResource(Res.string.send_again), { go.finish(if (abroad) Route.Abroad else Route.Send(t.accountId)) }, look = ButtonLook.Dark)
            }
        }
    }
}
