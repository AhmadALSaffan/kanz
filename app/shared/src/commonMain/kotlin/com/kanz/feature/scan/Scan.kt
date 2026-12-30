package com.kanz.feature.scan

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.*
import com.kanz.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

data class ScanState(val me: UserDto? = null, val busy: Boolean = false, val unknown: Boolean = false, val problem: Problem? = null)
sealed interface ScanEvent { data class Code(val text: String) : ScanEvent }
class ScanViewModel(session: SessionRepository, private val transfers: TransferRepository) : ViewModel() {
    private val scan = MutableStateFlow(ScanState())
    val state: StateFlow<ScanState> = combine(scan, session.state) { s, me -> s.copy(me = me.userOrNull) }.stateIn(viewModelScope, SharingStarted.Eagerly, ScanState(session.state.value.userOrNull))
    private val found = Channel<PersonDto>(Channel.BUFFERED); val effects = found.receiveAsFlow()
    private var last = ""
    fun onEvent(event: ScanEvent) { when (event) { is ScanEvent.Code -> {
        // The camera sees the same code many times a second.
        if (scan.value.busy || event.text == last) return
        last = event.text
        viewModelScope.launch {
            val id = Rules.kanzIdFromQr(event.text)
            if (id == null) scan.value = ScanState(unknown = true)
            else { scan.value = ScanState(busy = true); val r = transfers.find(id); scan.value = ScanState(busy = r is Outcome.Ok, problem = r.problemOrNull); r.onOk { found.send(it) } }
            delay(2_500); if (scan.value.busy.not()) scan.value = ScanState(); last = ""
        }
    } } }
}

/** 14 Scan and pay. */
@Composable
fun ScanScreen(route: Route.Scan, go: Navigator) {
    val vm = koinViewModel<ScanViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val haptics = LocalHapticFeedback.current
    var mine by rememberSaveable { mutableStateOf(route.myCode) }; var torch by remember { mutableStateOf(false) }; val permission = rememberCameraPermission(); val sharing = koinInject<Sharing>()
    StatusBarIcons(light = true)
    LaunchedEffect(Unit) { vm.effects.collect { haptics.performHapticFeedback(HapticFeedbackType.ContextClick); go.replace(Route.Amount(it.userId, it.kanzId, it.name)) } }
    val shareText = state.me?.let { stringResource(Res.string.share_code_text, it.kanzId) }.orEmpty()
    OnDark { Page(background = Modifier.background(KanzColors.Ink), top = { TopBar(stringResource(Res.string.scan_and_pay), go::back, dark = true) {
        if (!mine && permission.access == CameraAccess.Allowed) RoundButton(KanzIcon.Torch, stringResource(Res.string.torch), { torch = !torch }, back = if (torch) KanzColors.Saffron else Color.White.copy(alpha = 0.14f), front = if (torch) KanzColors.Deep else Color.White)
    } }, bottom = {
        if (mine) KanzButton(stringResource(Res.string.share_code), { sharing.text(shareText) }, look = ButtonLook.Glass, icon = KanzIcon.Share)
        else KanzButton(stringResource(Res.string.choose_person_instead), { go.replace(Route.Send()) }, look = ButtonLook.Glass)
    }) {
        Tabs(mine) { mine = it }
        AnimatedContent(mine, Modifier.fillMaxWidth(), transitionSpec = { fadeIn(tween(KanzMotion.Base)) togetherWith fadeOut(tween(KanzMotion.Fast)) }) { code ->
            Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) { if (code) state.me?.let { MyCode(it) } else Finder(state, permission, torch, { sharing.appSettings() }) { vm.onEvent(ScanEvent.Code(it)) } }
        }
    } }
}

@Composable
private fun Tabs(mine: Boolean, onChange: (Boolean) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 24.dp).background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(29.dp)).padding(5.dp)) {
    val half = maxWidth / 2; val x by animateDpAsState(if (mine) half else 0.dp, if (LocalReduceMotion.current) snap() else KanzMotion.settle())
    Box(Modifier.offset(x = x).size(half, 48.dp).background(Color.White, RoundedCornerShape(24.dp)))
    Row { listOf(false to Res.string.scan, true to Res.string.my_code).forEach { (value, text) -> Box(Modifier.weight(1f).height(48.dp).press(role = Role.Tab, haptic = HapticFeedbackType.SegmentTick) { onChange(value) }.semantics { selected = mine == value }, Alignment.Center) { Text(stringResource(text), color = if (mine == value) KanzColors.Ink else Color.White, style = Kanz.type.bodyStrong) } } }
}

@Composable
private fun Finder(state: ScanState, permission: CameraPermission, torch: Boolean, onSettings: () -> Unit, onCode: (String) -> Unit) {
    val shape = RoundedCornerShape(topStart = 146.dp, topEnd = 146.dp, bottomStart = 44.dp, bottomEnd = 44.dp); val reduce = LocalReduceMotion.current
    val line by if (reduce) remember { mutableFloatStateOf(0.5f) } else rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(1_600, easing = KanzMotion.Emphasized), RepeatMode.Reverse))
    val snapTo by animateFloatAsState(if (state.busy) 0.94f else 1f, if (reduce) snap() else KanzMotion.settle())
    Box(Modifier.size(292.dp, 340.dp).graphicsLayer { scaleX = snapTo; scaleY = snapTo }.clip(shape).background(KanzColors.ScanSurface).border(4.dp, KanzColors.Saffron, shape), Alignment.Center) {
        if (permission.access == CameraAccess.Allowed) { QrCamera(torch, onCode, Modifier.fillMaxSize().padding(4.dp).clip(shape)); if (!reduce) Box(Modifier.graphicsLayer { translationY = (line - 0.5f) * 260.dp.toPx() }.size(210.dp, 3.dp).background(KanzColors.Saffron, RoundedCornerShape(2.dp))) }
        else KanzIcon(KanzIcon.Scan, size = 56.dp, tint = KanzColors.Saffron)
    }
    val text = when {
        permission.access == CameraAccess.NoCamera -> stringResource(Res.string.no_camera); permission.access != CameraAccess.Allowed -> stringResource(Res.string.scan_permission)
        state.unknown -> stringResource(Res.string.scan_unknown); state.problem != null -> problemText(state.problem)!!; else -> stringResource(Res.string.scan_hint)
    }
    Text(text, Modifier.padding(top = 30.dp).semantics { liveRegion = LiveRegionMode.Polite }, if (state.unknown || state.problem != null) KanzColors.Saffron else Color.White, style = Kanz.type.section.copy(fontWeight = FontWeight.Normal, lineHeight = 26.sp), textAlign = TextAlign.Center)
    if (permission.access == CameraAccess.Unknown || permission.access == CameraAccess.Refused) {
        Text(stringResource(Res.string.scan_permission_text), Modifier.padding(top = 8.dp, bottom = 16.dp), Color.White.copy(alpha = 0.75f), style = Kanz.type.caption, textAlign = TextAlign.Center)
        KanzButton(stringResource(if (permission.access == CameraAccess.Unknown) Res.string.allow_camera else Res.string.open_settings), { if (permission.access == CameraAccess.Unknown) permission.ask() else onSettings() }, look = ButtonLook.White, height = 50.dp)
    }
}

@Composable
private fun MyCode(me: UserDto) {
    BrightScreen()
    val code = remember(me.kanzId) { Qr.encode(Rules.qrText(me.kanzId)) }; val label = stringResource(Res.string.my_code) + " " + me.kanzId
    Column(Modifier.appear(0, 40f).width(292.dp).background(Color.White, RoundedCornerShape(topStart = 146.dp, topEnd = 146.dp, bottomStart = 44.dp, bottomEnd = 44.dp)).padding(top = 34.dp, bottom = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(me.name, Tone.Saffron, size = 56.dp, fontSize = 18)
        Canvas(Modifier.padding(top = 18.dp).size(190.dp).semantics { contentDescription = label }) { val u = size.width / Qr.SIZE; code.forEachIndexed { r, row -> row.forEachIndexed { c, on -> if (on) drawRect(KanzColors.Ink, Offset(c * u, r * u), Size(u + 0.5f, u + 0.5f)) } } }
        Text(me.name, Modifier.padding(top = 18.dp, start = 16.dp, end = 16.dp), KanzColors.Ink, style = Kanz.type.section, textAlign = TextAlign.Center, maxLines = 1); Text(KanzMoney.ltr(me.kanzId), color = KanzColors.Subtle, style = Kanz.type.label)
    }
    Text(stringResource(Res.string.my_code_hint), Modifier.padding(top = 24.dp), Color.White, style = Kanz.type.body, textAlign = TextAlign.Center)
}
