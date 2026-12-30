package com.kanz.feature.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun HomeScreen(go: Navigator, onToggleAmounts: () -> Unit, onTab: (Tab) -> Unit) {
    val vm = koinViewModel<HomeViewModel>(); val state by vm.state.collectAsStateWithLifecycle()
    RefreshWhileVisible { vm.onEvent(HomeEvent.Tick) }
    StatusBarIcons(light = true)
    val home = state.load.value; val scroll = rememberScrollState(); val density = LocalDensity.current; val reduce = LocalReduceMotion.current
    val bar = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 64.dp; val barPx = with(density) { bar.roundToPx() }
    var full by remember { mutableIntStateOf(0) }
    // First open after unlocking: the header settles, then the drawers slide out from under it.
    val intro = remember { List(3) { Animatable(if (reduce || vm.introDone) 1f else 0f) } }
    LaunchedEffect(home != null) { if (home != null && !vm.introDone) { vm.onEvent(HomeEvent.IntroDone); intro.forEachIndexed { i, a -> launch { delay(i * KanzMotion.StaggerDrawer.toLong()); a.animateTo(1f, KanzMotion.settle()) } } } }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Spacer(Modifier.height(with(density) { full.toDp() }))
            home?.let { FamilyDrawer(it.family, Modifier.zIndex(2f).graphicsLayer { translationY = (intro[1].value - 1f) * 72.dp.toPx() }) { go.to(Route.Family) } }
            if (home != null) Box(Modifier.zIndex(1f).tuck(28.dp).graphicsLayer { translationY = (intro[2].value - 1f) * 40.dp.toPx() }.padding(horizontal = 26.dp).fillMaxWidth().height(38.dp).background(KanzColors.Saffron, RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)))
            Column(Modifier.background(Color.White).padding(horizontal = 20.dp).padding(top = 14.dp, bottom = BottomBarSpace + bottomInset())) {
                LoadContent(state.load, { vm.onEvent(HomeEvent.Refresh) }, placeholder = { HomePlaceholder() }) { HomeBody(it, state, go) }
            }
        }
        Hero(home, state, vm.seen, scroll, barPx, { full = it }, Modifier.graphicsLayer { translationY = (intro[0].value - 1f) * 24.dp.toPx() }, go, onToggleAmounts, onTab) { vm.onEvent(HomeEvent.BalanceShown(it)) }
    }
}

/** Slides a block up under the one above it, without leaving a gap. */
private fun Modifier.tuck(by: Dp) = layout { m, c -> val p = m.measure(c); val up = by.roundToPx(); layout(p.width, p.height - up) { p.place(0, -up) } }

@Composable
private fun Hero(home: HomeDto?, state: HomeState, seen: Money?, scroll: ScrollState, barPx: Int, onFull: (Int) -> Unit, modifier: Modifier, go: Navigator, onToggle: () -> Unit, onTab: (Tab) -> Unit, onShown: (Money) -> Unit) {
    val balance = home?.main?.balance
    var full by remember { mutableIntStateOf(0) }
    fun progress() = if (full <= barPx) 0f else (scroll.value.toFloat() / (full - barPx)).coerceIn(0f, 1f)
    Box(modifier.zIndex(3f).fillMaxWidth().clip(KanzShapes.HeroBottom).kanzHero().starPattern(412.dp, 0.dp, (-66).dp, 0.09f)) {
        Column(
            Modifier.fillMaxWidth().layout { m, c ->
                val p = m.measure(c.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                if (full != p.height) { full = p.height; onFull(p.height) }
                val h = (p.height - scroll.value).coerceAtLeast(barPx)
                layout(p.width, h) { p.placeWithLayer(0, (h - p.height) / 3) { alpha = (1f - progress() * 1.8f).coerceAtLeast(0f) } }
            }.topInset().padding(horizontal = 20.dp).padding(bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                val profile = stringResource(Res.string.tab_profile)
                Box(Modifier.press(onDark = true) { onTab(Tab.Profile) }.semantics { contentDescription = profile }) { MyAvatar(state.user?.name.orEmpty(), size = 46.dp, fontSize = 15) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoundButton(KanzIcon.Search, stringResource(Res.string.search), { go.to(Route.Activity()) }, back = Color.White.copy(alpha = 0.14f), front = Color.White)
                    val unread = home?.unread ?: 0
                    RoundButton(KanzIcon.Bell, if (unread > 0) stringResource(Res.string.notifications_count, unread) else stringResource(Res.string.notifications), { go.to(Route.Notifications) }, back = Color.White.copy(alpha = 0.14f), front = Color.White, badge = unread > 0)
                }
            }
            val toggle = stringResource(Res.string.toggle_balance)
            Row(Modifier.padding(top = 12.dp).height(44.dp).press(onDark = true, label = toggle, onClick = onToggle).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(stringResource(Res.string.available_balance), color = Color.White, style = Kanz.type.label); KanzIcon(KanzIcon.Eye, size = 18.dp, tint = Color.White)
            }
            if (balance == null) Placeholder(Modifier.padding(vertical = 8.dp).size(220.dp, 44.dp).graphicsLayer { alpha = 0.3f })
            else {
                val length = KanzMoney.number(balance).length
                // Very large amounts shrink in steps, down to 34 sp.
                val size = if (length <= 10) 50 else if (length <= 12) 42 else 34
                RollingAmount(balance, Kanz.type.amountHome.copy(fontSize = size.sp), signStyle = Kanz.type.amountHome.copy(fontSize = (size * 0.64f).sp, fontWeight = FontWeight.Normal), from = seen, color = Color.White) { onShown(balance) }
            }
            state.last4?.let { last4 -> CardChip(last4) }
            if (home != null) Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                val spent = home.spentThisMonth.isPositive
                if (spent) HeroPill({ onTab(Tab.Insights) }, Modifier.weight(1f, fill = false)) { FitText(stringResource(Res.string.spent_in, money(home.spentThisMonth, decimals = false), monthName(today().toString().take(7))), Modifier.weight(1f, fill = false), color = Color.White, style = Kanz.type.caption); KanzIcon(KanzIcon.Chevron, size = 14.dp, tint = Color.White) }
                // The handoff only reaches Add money from the family account and goals; the main account needs a way in too.
                val add = stringResource(Res.string.add_money)
                HeroPill({ go.to(Route.AddMoney()) }, Modifier.semantics { contentDescription = add }) { KanzIcon(KanzIcon.Add, size = 16.dp, tint = Color.White); if (!spent) Text(add, Modifier.clearAndSetSemantics { }, Color.White, style = Kanz.type.caption) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 24.dp), Arrangement.spacedBy(10.dp)) {
                HeroAction(KanzIcon.Send, stringResource(Res.string.send), true) { go.to(Route.Send()) }
                HeroAction(KanzIcon.Request, stringResource(Res.string.request)) { go.to(Route.Split) }
                HeroAction(KanzIcon.Bill, stringResource(Res.string.pay_bills)) { onTab(Tab.Payments) }
                HeroAction(KanzIcon.Scan, stringResource(Res.string.scan)) { go.to(Route.Scan()) }
            }
        }
        if (balance != null) Box(Modifier.align(Alignment.BottomCenter).height(64.dp).graphicsLayer { alpha = ((progress() - 0.6f) * 2.5f).coerceIn(0f, 1f) }.clearAndSetSemantics { }, Alignment.Center) { AmountText(balance, style = Kanz.type.section.copy(fontSize = 20.sp), color = Color.White) }
    }
}

@Composable
private fun CardChip(last4: String) {
    val clipboard = LocalClipboardManager.current; val messages = LocalMessages.current; val copied = stringResource(Res.string.copied); val label = stringResource(Res.string.copy_card, last4)
    Row(Modifier.height(44.dp).press(onDark = true) { clipboard.setText(AnnotatedString(last4)); messages.show(copied) }.padding(horizontal = 12.dp).semantics(mergeDescendants = true) { contentDescription = label }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Image(painterResource(Res.drawable.card_network), "Mastercard", Modifier.size(34.dp, 21.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(4) { Box(Modifier.size(5.dp).background(Color.White.copy(alpha = 0.8f), CircleShape)) } }
        Text(last4, color = Color.White, style = Kanz.type.body); KanzIcon(KanzIcon.Copy, size = 17.dp, tint = Color.White)
    }
}

@Composable
private fun HeroPill(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(modifier.press(onDark = true, onClick = onClick).height(34.dp).background(Color(0x6B1C040A), RoundedCornerShape(17.dp)).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically, content = content)
@Composable
private fun RowScope.HeroAction(icon: KanzIcon, text: String, main: Boolean = false, onClick: () -> Unit) = Column(Modifier.weight(1f).press(onDark = !main, onClick = onClick), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Box(Modifier.size(64.dp, 62.dp).background(if (main) Color.White else Color(0x572B0710), RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 18.dp, bottomEnd = 18.dp)), Alignment.Center) { KanzIcon(icon, size = 24.dp, tint = if (main) KanzColors.Pomegranate else Color.White) }
    FitText(text, color = Color.White, style = Kanz.type.caption)
}

@Composable
private fun FamilyDrawer(family: FamilySummary?, modifier: Modifier, onClick: () -> Unit) =
    Row(modifier.tuck(34.dp).padding(horizontal = 12.dp).fillMaxWidth().becomes("family").press(onDark = true, onClick = onClick).clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)).background(KanzColors.Palm).padding(start = 18.dp, end = 18.dp, top = 46.dp, bottom = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        if (family == null) {
            Box(Modifier.size(36.dp).background(Color.White.copy(alpha = 0.14f), CircleShape), Alignment.Center) { KanzIcon(KanzIcon.People, size = 20.dp, tint = KanzColors.Mint) }
            Text(stringResource(Res.string.family_create), Modifier.weight(1f), Color.White, style = Kanz.type.bodyStrong)
        } else {
        Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) { family.members.take(3).forEachIndexed { i, m ->
            val tone = if (m.isMe) Tone.Saffron else Tone.Mint
            Box(Modifier.size(36.dp).background(if (i == 0) tone.back else KanzColors.Palm, CircleShape).padding(if (i == 0) 0.dp else 2.dp).clip(CircleShape).background(tone.back).clearAndSetSemantics { }, Alignment.Center) { val photo = LocalMyPhoto.current; if (m.isMe && photo != null) Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Text(initials(m.person.name), color = tone.front, style = Kanz.type.small.copy(fontWeight = FontWeight.SemiBold)) }
        } }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(accountName(family.account), color = KanzColors.Mint, style = Kanz.type.caption); AmountText(family.account.balance, style = Kanz.type.section, color = Color.White) }
        }
        KanzIcon(KanzIcon.Chevron, tint = Color.White)
    }

@Composable
private fun HomeBody(home: HomeDto, state: HomeState, go: Navigator) = Column {
    val section = Kanz.type.section.copy(fontSize = 18.sp)
    if (home.pendingRequests > 0) Box(Modifier.padding(bottom = 10.dp).press { go.to(Route.Requests) }.background(KanzColors.Peach, KanzShapes.Tile).padding(12.dp)) {
        ListRow(stringResource(Res.string.requests_waiting), stringResource(Res.string.requests_waiting_text), leading = { ArchTile(KanzIcon.Request, Tone.White) }) { RowChevron() }
    }
    HomeHeading(stringResource(Res.string.savings_goals), section, stringResource(Res.string.see_all).takeIf { home.goals.isNotEmpty() }) { go.to(Route.Goals) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
        state.goals.forEach { g ->
            GoalTile(g.photo, g.name, stringResource(Res.string.percent_saved, g.saved.percentOf(g.target).coerceAtMost(100).toString()), Modifier.weight(1f), "goal-${g.id}") { go.to(Route.Goal(g.id, g.photo.name)) }
        }
        if (state.goals.isEmpty()) GoalTile(GoalPhoto.NONE, stringResource(Res.string.start_goal), stringResource(Res.string.start_goal_text), Modifier.weight(1f), null) { go.to(Route.EditGoal()) }
        else if (state.goals.size == 1) Spacer(Modifier.weight(1f))
    }
    Spacer(Modifier.height(8.dp))
    HomeHeading(stringResource(Res.string.recent_activity), section, stringResource(Res.string.see_all).takeIf { home.recent.isNotEmpty() }) { go.to(Route.Activity()) }
    if (home.recent.isEmpty()) EmptyState(KanzIcon.Clock, stringResource(Res.string.empty_activity), stringResource(Res.string.empty_activity_text), button = stringResource(Res.string.add_money)) { go.to(Route.AddMoney()) }
    else Rows { home.recent.take(5).forEachIndexed { i, t -> key(t.id) { TransactionRow(t, { go.to(t.toRoute()) }, Modifier.appear(i)) } } }
}

@Composable
private fun HomeHeading(title: String, style: androidx.compose.ui.text.TextStyle, action: String?, onAction: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Text(title, Modifier.semantics { heading() }, style = style); if (action != null) TextAction(action, onAction)
}

@Composable
private fun GoalTile(photo: GoalPhoto, title: String, text: String, modifier: Modifier, key: String?, onClick: () -> Unit) = Row(modifier.fillMaxHeight().press(onClick = onClick).background(KanzColors.Mist, KanzShapes.Tile).padding(10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    GoalImage(photo, 46.dp, if (key != null) Modifier.travels(key) else Modifier)
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { Text(title, style = Kanz.type.label.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis); Text(text, color = KanzColors.Subtle, style = Kanz.type.small) }
}

@Composable
private fun HomePlaceholder() = Column { Placeholder(Modifier.padding(vertical = 14.dp).size(130.dp, 16.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { repeat(2) { Placeholder(Modifier.weight(1f).height(72.dp), KanzShapes.Tile) } }; Placeholder(Modifier.padding(top = 26.dp, bottom = 14.dp).size(130.dp, 16.dp)); PlaceholderRows(3) }
