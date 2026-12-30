package com.kanz.designsystem

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kanz.resources.*
import org.jetbrains.compose.resources.stringResource

/** Tile color pairs. */
enum class Tone(val back: Color, val front: Color) {
    Mint(KanzColors.Mint, KanzColors.Palm), Peach(KanzColors.Peach, KanzColors.Pomegranate), Saffron(KanzColors.Saffron, KanzColors.Deep), Palm(KanzColors.Palm, KanzColors.Mint),
    Mist(KanzColors.Mist, KanzColors.Ink), White(Color.White, KanzColors.Pomegranate), WhiteInk(Color.White, KanzColors.Ink), WhitePalm(Color.White, KanzColors.Palm),
    OnDark(Color.White.copy(alpha = 0.14f), Color.White), Ember(KanzColors.Ember, KanzColors.Deep);
    companion object {
        /** The color comes from the record's id, so it never changes for one person. */
        fun of(id: String) = listOf(Mint, Peach, Saffron, Palm)[id.fold(0) { h, c -> h * 31 + c.code }.mod(4)]
    }
}

/** First letters of the first and last name; one letter in Arabic. */
fun initials(name: String): String {
    val words = name.trim().split(' ').filter { it.isNotEmpty() }
    val first = words.firstOrNull()?.firstOrNull() ?: return ""
    if (first in '\u0600'..'\u06FF' || words.size == 1) return first.uppercase()
    return first.uppercase() + words.last().first().uppercase()
}

@Composable
fun ArchTile(icon: KanzIcon, tone: Tone, modifier: Modifier = Modifier, size: Dp = 44.dp, height: Dp = size, iconSize: Dp = size * 0.46f, label: String? = null) =
    Box(modifier.size(size, height).background(tone.back, KanzShapes.arch(size)), Alignment.Center) { KanzIcon(icon, size = iconSize, tint = tone.front, label = label) }

@Composable
fun Avatar(name: String, tone: Tone, modifier: Modifier = Modifier, size: Dp = 44.dp, fontSize: Int = 14) =
    Box(modifier.size(size).background(tone.back, KanzShapes.arch(size)).clearAndSetSemantics { }, Alignment.Center) {
        Text(initials(name), color = tone.front, style = Kanz.type.label.copy(fontWeight = FontWeight.SemiBold, fontSize = fontSize.sp, lineHeight = (fontSize + 4).sp), maxLines = 1)
    }

// ---- Buttons ----

enum class ButtonLook(val back: Color, val front: Color) {
    Pomegranate(KanzColors.Pomegranate, Color.White), Palm(KanzColors.Palm, Color.White), Ink(KanzColors.Ink, Color.White), White(Color.White, KanzColors.Ink), Mist(KanzColors.Mist, KanzColors.Ink),
    Dark(KanzColors.Deep.copy(alpha = 0.42f), Color.White), Glass(Color.White.copy(alpha = 0.14f), Color.White), Peach(KanzColors.Peach, KanzColors.Pomegranate), Clear(Color.Transparent, KanzColors.Ink), Saffron(KanzColors.Saffron, KanzColors.Deep),
}

@Composable
fun KanzButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, look: ButtonLook = ButtonLook.Pomegranate, icon: KanzIcon? = null, enabled: Boolean = true, loading: Boolean = false, height: Dp = 58.dp) {
    val back by animateColorAsState(if (enabled) look.back else KanzColors.Mist, tween(KanzMotion.Fast))
    val front by animateColorAsState(if (enabled) look.front else KanzColors.Subtle, tween(KanzMotion.Fast))
    val busy = stringResource(Res.string.loading)
    Box(
        modifier.fillMaxWidth().heightIn(min = height).press(enabled && !loading, onDark = look == ButtonLook.Dark || look == ButtonLook.Glass, onClick = onClick)
            .clip(RoundedCornerShape(height / 2)).background(back).padding(horizontal = 16.dp, vertical = 6.dp).semantics { if (loading) stateDescription = busy },
        Alignment.Center,
    ) {
        if (loading) PulsingArches(front)
        Row(Modifier.alpha(if (loading) 0f else 1f), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            icon?.let { KanzIcon(it, size = 22.dp, tint = front) }
            Text(text, color = front, style = Kanz.type.button, textAlign = TextAlign.Center)
        }
    }
}

/** Shown in place of a button's text while it works. */
@Composable
fun PulsingArches(color: Color, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val time by if (reduce) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)))
    Row(modifier, Arrangement.spacedBy(6.dp)) {
        repeat(3) { i -> Box(Modifier.size(10.dp).graphicsLayer { val p = (time - i * 0.18f).mod(1f); alpha = if (reduce) 1f else 0.35f + 0.65f * (if (p < 0.5f) p * 2 else 2 - p * 2) }.background(color, KanzShapes.arch(10.dp))) }
    }
}

@Composable
fun RoundButton(icon: KanzIcon, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, back: Color = KanzColors.Mist, front: Color = KanzColors.Ink, size: Dp = 46.dp, badge: Boolean = false) =
    Box(modifier.size(size).press(onDark = front == Color.White, onClick = onClick).clip(CircleShape).background(back).semantics { contentDescription = label }, Alignment.Center) {
        KanzIcon(icon, tint = front)
        if (badge) Box(Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 12.dp).size(9.dp).background(KanzColors.Saffron, CircleShape))
    }

/** 44 dp text action, such as "See all". */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = KanzColors.Subtle, style: TextStyle = Kanz.type.caption) =
    Box(modifier.heightIn(min = 44.dp).widthIn(min = 44.dp).press(onClick = onClick), Alignment.CenterEnd) { Text(text, color = color, style = style) }

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, dark: Boolean = false, plain: Boolean = false, action: @Composable () -> Unit = {}) {
    val front = if (dark) Color.White else KanzColors.Ink
    val back = if (dark) Color.White.copy(alpha = 0.14f) else if (plain) Color.White else KanzColors.Mist
    Box(modifier.fillMaxWidth().heightIn(min = 46.dp)) {
        if (onBack != null) RoundButton(KanzIcon.Back, stringResource(Res.string.back), onBack, Modifier.align(Alignment.CenterStart), back, front)
        Text(title, Modifier.align(Alignment.Center).padding(horizontal = 58.dp).semantics { heading() }, color = front, style = Kanz.type.topBar, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Box(Modifier.align(Alignment.CenterEnd)) { action() }
    }
}

// ---- Rows ----

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}, top: Dp = 14.dp) =
    Row(modifier.fillMaxWidth().padding(top = top).heightIn(min = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = Kanz.type.section)
        if (action != null) TextAction(action, onAction)
    }

@Composable
fun ListRow(title: String, subtitle: String?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, leading: @Composable () -> Unit, trailing: @Composable () -> Unit = {}) =
    Row(modifier.fillMaxWidth().heightIn(min = 46.dp).then(if (onClick != null) Modifier.press(onClick = onClick) else Modifier).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        leading()
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, style = Kanz.type.bodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, color = KanzColors.Subtle, style = Kanz.type.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }

@Composable
fun RowChevron() = KanzIcon(KanzIcon.Chevron, size = 18.dp, tint = KanzColors.Subtle)

@Composable
fun FactRow(label: String, value: String, modifier: Modifier = Modifier) =
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, Arrangement.spacedBy(16.dp)) {
        Text(label, color = KanzColors.Subtle, style = Kanz.type.label)
        Text(value, Modifier.weight(1f), color = KanzColors.Ink, style = Kanz.type.label.copy(fontWeight = FontWeight.Medium), textAlign = TextAlign.End)
    }

@Composable
fun TotalRow(label: String, content: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(label, color = KanzColors.Subtle, style = Kanz.type.body); content() }

@Composable
fun DashedLine(color: Color = KanzColors.Line, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(2.dp).drawBehind { drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))) })

/** Peach panel inside the page: warnings and errors. */
@Composable
fun NoticePanel(text: String, modifier: Modifier = Modifier, icon: KanzIcon = KanzIcon.Shield) =
    Row(modifier.fillMaxWidth().background(KanzColors.Peach, KanzShapes.Field).padding(16.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp)) {
        KanzIcon(icon, tint = KanzColors.Pomegranate)
        Text(text, color = KanzColors.Deep, style = Kanz.type.caption)
    }

@Composable
fun ErrorPanel(text: String?, modifier: Modifier = Modifier) =
    AnimatedVisibility(text != null, modifier, fadeIn(tween(KanzMotion.Base)) + expandVertically(tween(KanzMotion.Base)), fadeOut(tween(KanzMotion.Fast)) + shrinkVertically(tween(KanzMotion.Fast))) {
        var last by remember { mutableStateOf(text.orEmpty()) }
        if (text != null) last = text
        NoticePanel(last)
    }

@Composable
fun Tip(text: String, modifier: Modifier = Modifier, icon: KanzIcon = KanzIcon.Shield) =
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { KanzIcon(icon, size = 22.dp, tint = KanzColors.Pomegranate); Text(text, color = KanzColors.Subtle, style = Kanz.type.label) }

// ---- Choices ----

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp = 44.dp) {
    val back by animateColorAsState(if (selected) KanzColors.Ink else KanzColors.Mist, tween(KanzMotion.Base))
    val front by animateColorAsState(if (selected) Color.White else KanzColors.Ink, tween(KanzMotion.Base))
    Box(modifier.heightIn(min = height).press(role = Role.Tab, haptic = HapticFeedbackType.SegmentTick, onClick = onClick).clip(RoundedCornerShape(height / 2)).background(back).padding(horizontal = 18.dp).semantics { this.selected = selected }, Alignment.Center) {
        Text(text, color = front, style = Kanz.type.label, maxLines = 1)
    }
}

/** Filled arch check used in choice cards and lists. */
@Composable
fun ArchCheck(checked: Boolean, color: Color = KanzColors.Pomegranate, size: Dp = 26.dp) {
    val fill by animateColorAsState(if (checked) color else Color.White, tween(KanzMotion.Fast))
    val edge by animateColorAsState(if (checked) color else KanzColors.ControlOutline, tween(KanzMotion.Fast))
    val pop by animateFloatAsState(if (checked) 1f else 0f, if (LocalReduceMotion.current) snap() else KanzMotion.playful())
    Box(Modifier.size(size).background(fill, KanzShapes.arch(size)).border(2.dp, edge, KanzShapes.arch(size)), Alignment.Center) {
        KanzIcon(KanzIcon.Check, Modifier.graphicsLayer { scaleX = pop; scaleY = pop; alpha = pop.coerceIn(0f, 1f) }, size = 16.dp, tint = Color.White)
    }
}

/** White card with a border that shows it is chosen. */
@Composable
fun ChoiceCard(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = KanzColors.Pomegranate, role: Role = Role.RadioButton, content: @Composable RowScope.() -> Unit) {
    val edge by animateColorAsState(if (selected) color else KanzColors.Line, tween(KanzMotion.Base))
    Row(
        modifier.fillMaxWidth().heightIn(min = 78.dp).press(role = role, haptic = HapticFeedbackType.SegmentTick, onClick = onClick).background(Color.White, KanzShapes.Card).border(2.dp, edge, KanzShapes.Card)
            .padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) { this.selected = selected },
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically, content,
    )
}

/** The thumb is an arch and stretches to 28 dp on the way. */
@Composable
fun KanzSwitch(checked: Boolean, onChange: (Boolean) -> Unit, label: String, enabled: Boolean = true) {
    val reduce = LocalReduceMotion.current
    val place by animateFloatAsState(if (checked) 1f else 0f, if (reduce) snap() else KanzMotion.settle())
    val track by animateColorAsState(if (checked) KanzColors.IncomeGreen else KanzColors.SwitchOff, tween(KanzMotion.Base))
    val stretch = (1f - kotlin.math.abs(place.coerceIn(0f, 1f) - 0.5f) * 2f) * 4f
    Box(Modifier.size(52.dp, 44.dp).press(enabled, Role.Switch, haptic = if (checked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn) { onChange(!checked) }
        .semantics { contentDescription = label; toggleableState = if (checked) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off }, Alignment.Center) {
        Box(Modifier.size(52.dp, 30.dp).background(track, RoundedCornerShape(15.dp)).padding(3.dp)) {
            Box(Modifier.offset(x = (22f * place - if (checked) stretch else 0f).coerceIn(0f, 22f).dp).size((24f + stretch).dp, 24.dp).background(Color.White, KanzShapes.arch(24.dp)))
        }
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit, icon: KanzIcon? = null, tone: Tone = Tone.Peach, enabled: Boolean = true) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        icon?.let { ArchTile(it, tone) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(title, style = Kanz.type.bodyStrong); Text(subtitle, color = KanzColors.Subtle, style = Kanz.type.small) }
        KanzSwitch(checked, onChange, title, enabled)
    }

// ---- States ----

@Composable
fun EmptyState(icon: KanzIcon, title: String, text: String, modifier: Modifier = Modifier, button: String? = null, onClick: () -> Unit = {}) =
    Column(modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        ArchTile(icon, Tone.Mist, size = 96.dp, iconSize = 36.dp)
        Spacer(Modifier.height(8.dp))
        Text(title, style = Kanz.type.section, textAlign = TextAlign.Center)
        Text(text, color = KanzColors.Subtle, style = Kanz.type.body, textAlign = TextAlign.Center)
        if (button != null) KanzButton(button, onClick, Modifier.padding(top = 12.dp).widthIn(max = 240.dp), ButtonLook.Ink, height = 50.dp)
    }

val PlaceholderColor = Color(0xFFEFE8E6)

/** Placeholder of the exact size of the content it stands for. */
@Composable
fun Placeholder(modifier: Modifier, shape: Shape = RoundedCornerShape(8.dp)) { val pulse = rememberPulse(); Box(modifier.graphicsLayer { alpha = pulse.value }.background(PlaceholderColor, shape)) }

@Composable
fun PlaceholderRows(count: Int, modifier: Modifier = Modifier) = Column(modifier.clearAndSetSemantics { }, Arrangement.spacedBy(14.dp)) {
    repeat(count) {
        Row(Modifier.fillMaxWidth().height(46.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Placeholder(Modifier.size(44.dp), KanzShapes.arch(44.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) { Placeholder(Modifier.size(130.dp, 13.dp)); Placeholder(Modifier.size(80.dp, 10.dp)) }
            Placeholder(Modifier.size(64.dp, 13.dp))
        }
    }
}

// ---- Progress ----

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp, color: Color = KanzColors.Pomegranate, track: Color = KanzColors.TrackNeutral) {
    val reduce = LocalReduceMotion.current
    val shown = remember { Animatable(if (reduce) fraction else 0f) }
    LaunchedEffect(fraction) { if (reduce) shown.snapTo(fraction) else shown.animateTo(fraction, KanzMotion.playful()) }
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(track).semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f) }) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(shown.value.coerceIn(0f, 1f)).background(color, RoundedCornerShape(height / 2)))
    }
}

/** Steps of opening an account. */
@Composable
fun Steps(done: Int, of: Int = 3, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    repeat(of) { i -> val c by animateColorAsState(if (i < done) KanzColors.Pomegranate else KanzColors.Line, tween(KanzMotion.Base)); Box(Modifier.weight(1f).height(5.dp).background(c, RoundedCornerShape(3.dp))) }
}

/** Keeps the color of the surroundings for texts inside dark areas. */
@Composable
fun OnDark(content: @Composable () -> Unit) = CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
