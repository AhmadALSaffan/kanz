package com.kanz.designsystem

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.*
import com.kanz.resources.*
import org.jetbrains.compose.resources.stringResource

/** Content starts 40 dp from the top as designed, or lower when the status bar is taller. */
@Composable
fun Modifier.topInset(extra: Dp = 0.dp): Modifier { val bar = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding(); return padding(top = max(bar + 6.dp, 40.dp) + extra) }

@Composable
fun bottomInset(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * The usual page: fixed top bar, scrolling content, and buttons that stay 24 dp above the bottom edge.
 * With a tall text size or a small phone the content scrolls instead of being cut.
 */
@Composable
fun Page(
    modifier: Modifier = Modifier, top: @Composable () -> Unit = {}, bottom: (@Composable ColumnScope.() -> Unit)? = null, scroll: ScrollState = rememberScrollState(),
    background: Modifier = Modifier.background(Color.White), side: Dp = 20.dp, bottomSpace: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit,
) = Column(modifier.fillMaxSize().then(background).topInset().imePadding()) {
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Box(Modifier.padding(horizontal = 20.dp)) { top() }
    Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = side)) { content(); Spacer(Modifier.height(bottomSpace)) }
    if (bottom != null) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = if (keyboard) 12.dp else 24.dp + bottomInset()), Arrangement.spacedBy(10.dp), content = bottom)
}

enum class Tab(val icon: KanzIcon) { Home(KanzIcon.Home), Cards(KanzIcon.Card), Payments(KanzIcon.Bill), Insights(KanzIcon.Insights), Profile(KanzIcon.Profile) }

@Composable
fun tabName(tab: Tab) = stringResource(when (tab) { Tab.Home -> Res.string.tab_home; Tab.Cards -> Res.string.tab_cards; Tab.Payments -> Res.string.tab_payments; Tab.Insights -> Res.string.tab_insights; Tab.Profile -> Res.string.tab_profile })

/** Space a tab's list needs to scroll clear of the bottom bar. */
val BottomBarSpace = 112.dp

@Composable
fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(Res.string.navigation); val reduce = LocalReduceMotion.current
    Box(modifier.fillMaxWidth().height(112.dp + bottomInset()).background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0f), 0.46f to Color.White)).padding(horizontal = 20.dp).padding(bottom = 20.dp + bottomInset()), Alignment.BottomCenter) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp).clip(KanzShapes.NavBar).background(KanzColors.Ink).padding(6.dp).selectableGroup().semantics { contentDescription = label }) {
            val full = Kanz.type.label.copy(fontWeight = FontWeight.Medium); val selectedName = tabName(selected); val measurer = rememberTextMeasurer()
            val wide = with(LocalDensity.current) { remember(selectedName, full, this) { measurer.measure(selectedName, full, maxLines = 1).size.width }.toDp() }
            // Large text: the name gets as much room as the other tabs can spare, and shrinks beyond that.
            val fit = ((maxWidth - 192.dp - 60.dp) / wide).coerceAtMost(1f); val style = full.copy(fontSize = full.fontSize * fit); val text = wide * fit
            val pill = (text + 72.dp).coerceIn(100.dp, maxWidth - 192.dp); val item = (maxWidth - pill) / 4 // icon, gap and side space around the name
            val start by animateDpAsState(item * selected.ordinal, if (reduce) snap() else KanzMotion.settle())
            Box(Modifier.offset(x = start).size(pill, 52.dp).background(Color.White, RoundedCornerShape(26.dp)))
            Row(Modifier.fillMaxSize()) {
                Tab.entries.forEach { tab ->
                    val active = tab == selected
                    val width by animateDpAsState(if (active) pill else item, if (reduce) snap() else KanzMotion.settle())
                    val tint by animateColorAsState(if (active) KanzColors.Ink else Color.White, tween(KanzMotion.Fast))
                    val name = tabName(tab)
                    Row(Modifier.width(width).fillMaxHeight().press(role = Role.Tab) { onSelect(tab) }.semantics { this.selected = active; contentDescription = name }, Arrangement.Center, Alignment.CenterVertically) {
                        KanzIcon(tab.icon, size = 22.dp, tint = tint)
                        AnimatedVisibility(active, enter = fadeIn(tween(KanzMotion.Fast, 140)), exit = fadeOut(tween(60)) ) {
                            Text(name, Modifier.padding(start = 8.dp).clearAndSetSemantics { }, KanzColors.Ink, style = style, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

/** Bottom sheet in the Kanz look. */
@Composable
fun KanzSheet(onDismiss: () -> Unit, title: String? = null, text: String? = null, scrolls: Boolean = true, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp), containerColor = Color.White, contentColor = KanzColors.Ink, tonalElevation = 0.dp, scrimColor = KanzColors.Deep.copy(alpha = 0.55f),
    dragHandle = { Box(Modifier.padding(top = 12.dp, bottom = 8.dp).size(40.dp, 5.dp).background(KanzColors.TrackNeutral, RoundedCornerShape(3.dp))) },
) {
    Column(Modifier.fillMaxWidth().then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 24.dp)) {
        title?.let { Text(it, Modifier.semantics { heading() }, style = Kanz.type.title.copy(fontSize = 22.sp, lineHeight = 30.sp)) }
        text?.let { Text(it, Modifier.padding(top = 6.dp), color = KanzColors.Subtle, style = Kanz.type.body) }
        if (title != null) Spacer(Modifier.height(20.dp))
        content()
    }
}

/** A question before something that cannot be undone. */
@Composable
fun ConfirmSheet(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, busy: Boolean = false, error: String? = null, look: ButtonLook = ButtonLook.Pomegranate) = KanzSheet(onDismiss, title, text) {
    ErrorPanel(error, Modifier.padding(bottom = 14.dp))
    KanzButton(confirm, onConfirm, look = look, loading = busy)
    Spacer(Modifier.height(10.dp))
    KanzButton(stringResource(Res.string.cancel), onDismiss, look = ButtonLook.Mist)
}

/** Short message above the bottom edge, with an optional action such as Undo. */
class Messages { var current by mutableStateOf<Message?>(null); private set
    data class Message(val text: String, val action: String?, val onAction: () -> Unit, val id: Long)
    private var next = 0L
    fun show(text: String, action: String? = null, onAction: () -> Unit = {}) { current = Message(text, action, onAction, next++) }
    fun clear() { current = null }
}
val LocalMessages = staticCompositionLocalOf { Messages() }

@Composable
fun MessageHost(messages: Messages, modifier: Modifier = Modifier) {
    val message = messages.current
    LaunchedEffect(message?.id) { if (message != null) { kotlinx.coroutines.delay(if (message.action != null) 6_000 else 3_000); messages.clear() } }
    AnimatedContent(message, modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 96.dp + bottomInset()), transitionSpec = { (fadeIn(tween(KanzMotion.Base)) + slideInVertically(tween(KanzMotion.Base, easing = KanzMotion.Decelerate)) { it / 3 }) togetherWith fadeOut(tween(KanzMotion.Fast)) }, contentKey = { it?.id }) { m ->
        if (m != null) Row(Modifier.fillMaxWidth().clip(KanzShapes.Tile).background(KanzColors.Ink).padding(start = 18.dp, end = 8.dp).heightIn(min = 52.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(m.text, Modifier.weight(1f).padding(vertical = 14.dp), Color.White, style = Kanz.type.label)
            m.action?.let { a -> TextAction(a, { m.onAction(); messages.clear() }, Modifier.padding(horizontal = 10.dp), KanzColors.Saffron, Kanz.type.label.copy(fontWeight = FontWeight.Medium)) }
        }
    }
}
