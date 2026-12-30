package com.kanz.feature.auth

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.kanz.platform.PhoneReminders
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

// ---- Create a PIN ----

/** The PIN is typed twice. [first] holds the first one while the person repeats it. */
data class NewPinState(val typed: String = "", val first: String? = null, val busy: Boolean = false, val weak: Boolean = false, val different: Boolean = false, val problem: Problem? = null, val mistakes: Int = 0)
sealed interface NewPinEvent { data class Digit(val value: Char) : NewPinEvent; data object Delete : NewPinEvent; data object StartAgain : NewPinEvent; data object SignOut : NewPinEvent }

/** Also used to change the PIN: then [save] sends the old one too. */
class NewPinLogic(private val scope: kotlinx.coroutines.CoroutineScope, private val save: suspend (String) -> Outcome<Unit>) {
    private val _state = MutableStateFlow(NewPinState())
    val state: StateFlow<NewPinState> = _state.asStateFlow()
    fun digit(value: Char) {
        val s = _state.value
        if (s.busy || s.typed.length >= Rules.PIN_LENGTH) return
        val pin = s.typed + value
        _state.value = s.copy(typed = pin, weak = false, different = false, problem = null)
        if (pin.length == Rules.PIN_LENGTH) scope.launch { delay(180); complete(pin) }
    }
    fun delete() = _state.update { if (it.busy) it else it.copy(typed = it.typed.dropLast(1)) }
    fun startAgain() { _state.value = NewPinState() }
    private suspend fun complete(pin: String) {
        val s = _state.value
        when {
            s.first == null && Rules.isWeakPin(pin) -> _state.value = NewPinState(weak = true, mistakes = s.mistakes + 1)
            s.first == null -> _state.value = NewPinState(first = pin, mistakes = s.mistakes)
            s.first != pin -> _state.value = NewPinState(different = true, mistakes = s.mistakes + 1)
            else -> { _state.update { it.copy(busy = true) }; save(pin).problemOrNull?.let { _state.value = NewPinState(problem = it, mistakes = s.mistakes) } }
        }
    }
}

class CreatePinViewModel(private val session: SessionRepository) : ViewModel() {
    private val logic = NewPinLogic(viewModelScope) { session.createPin(it) }
    val state = logic.state
    fun onEvent(event: NewPinEvent) = when (event) { is NewPinEvent.Digit -> logic.digit(event.value); NewPinEvent.Delete -> logic.delete(); NewPinEvent.StartAgain -> logic.startAgain(); NewPinEvent.SignOut -> { viewModelScope.launch { session.signOut() }; Unit } }
}

@Composable
fun CreatePinScreen() {
    val vm = koinViewModel<CreatePinViewModel>(); val state by vm.state.collectAsStateWithLifecycle()
    StatusBarIcons(light = false)
    NewPinContent(state, stringResource(Res.string.pin), { if (state.first != null) vm.onEvent(NewPinEvent.StartAgain) else vm.onEvent(NewPinEvent.SignOut) }, vm::onEvent, steps = true)
}

@Composable
fun NewPinContent(state: NewPinState, title: String, onBack: () -> Unit, on: (NewPinEvent) -> Unit, steps: Boolean = false) {
    val shake = rememberShake(); LaunchedEffect(state.mistakes) { if (state.mistakes > 0) shake.shake() }
    Page(top = { Column { TopBar(title, onBack); if (steps) Steps(3, modifier = Modifier.padding(top = 20.dp)) } }, bottom = { Keypad({ on(NewPinEvent.Digit(it)) }, { on(NewPinEvent.Delete) }, keyHeight = 62.dp, enabled = !state.busy) }) {
        FormTitle(stringResource(if (state.first == null) Res.string.pin_create else Res.string.pin_repeat), stringResource(if (state.first == null) Res.string.pin_create_text else Res.string.pin_repeat_text))
        Box(Modifier.fillMaxWidth().padding(top = 14.dp), Alignment.Center) { if (state.busy) PulsingArches(KanzColors.Pomegranate, Modifier.padding(4.dp)) else PinDots(state.typed.length, shake, KanzColors.Pomegranate) }
        ErrorPanel(if (state.weak) stringResource(Res.string.pin_weak) else if (state.different) stringResource(Res.string.pin_no_match) else problemText(state.problem), Modifier.padding(top = 26.dp))
    }
}

// ---- 05 Account ready ----

data class ReadyState(val name: String = "", val last4: String? = null, val biometric: BiometricKind = BiometricKind.None, val busy: Boolean = false)
sealed interface ReadyEvent { data class TurnOn(val prompt: String) : ReadyEvent; data object NotNow : ReadyEvent }

class ReadyViewModel(private val session: SessionRepository, private val cards: CardRepository, private val settings: SettingsRepository, private val reminders: PhoneReminders) : ViewModel() {
    private val busy = MutableStateFlow(false)
    val state: StateFlow<ReadyState> = combine(session.state, cards.cards.snapshot, busy) { s, c, b -> ReadyState(s.userOrNull?.name.orEmpty(), c?.value?.firstOrNull { it.isMain }?.last4, session.biometricKind, b) }.stateIn(viewModelScope, SharingStarted.Eagerly, ReadyState(biometric = session.biometricKind))
    init { viewModelScope.launch { cards.cards.refresh() } }
    fun onEvent(event: ReadyEvent) { when (event) {
        ReadyEvent.NotNow -> session.finishWelcome()
        is ReadyEvent.TurnOn -> if (!busy.value) viewModelScope.launch {
            busy.value = true
            if (session.biometricKind != BiometricKind.None) session.enableBiometrics(null, event.prompt)
            val allowed = reminders.ask(); settings.change { it.copy(reminders = allowed) }
            session.finishWelcome()
        }
    } }
}

@Composable
fun ReadyScreen() {
    val vm = koinViewModel<ReadyViewModel>(); val state by vm.state.collectAsStateWithLifecycle()
    val reduce = LocalReduceMotion.current
    StatusBarIcons(light = false)
    val swing = remember { Animatable(if (reduce) -7f else -20f) }
    LaunchedEffect(Unit) { swing.animateTo(-7f, KanzMotion.playful()) }
    val prompt = stringResource(Res.string.unlock_biometric) + "\n" + stringResource(Res.string.not_now)
    Page(top = { Steps(3, modifier = Modifier.padding(top = 20.dp)) }, bottom = {
        KanzButton(stringResource(Res.string.ready_turn_on), { vm.onEvent(ReadyEvent.TurnOn(prompt)) }, look = ButtonLook.Ink, loading = state.busy)
        KanzButton(stringResource(Res.string.not_now), { vm.onEvent(ReadyEvent.NotNow) }, look = ButtonLook.Clear, enabled = !state.busy)
    }) {
        Column(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BankCard(CardColor.POMEGRANATE, stringResource(Res.string.card_debit), state.last4 ?: "••••", state.name, Modifier.widthIn(max = 316.dp).graphicsLayer { rotationZ = swing.value }, 200.dp)
            Text(stringResource(Res.string.ready_title, firstName(state.name)), Modifier.padding(top = 58.dp, bottom = 10.dp).semantics { heading() }, style = Kanz.type.title.copy(fontSize = 31.sp, lineHeight = 40.sp), textAlign = TextAlign.Center)
            Text(stringResource(Res.string.ready_text), color = KanzColors.Subtle, style = Kanz.type.body.copy(fontSize = 16.sp, lineHeight = 25.sp), textAlign = TextAlign.Center)
        }
        Column(Modifier.fillMaxWidth().padding(top = 34.dp).background(KanzColors.Mist, KanzShapes.Card).padding(18.dp), Arrangement.spacedBy(14.dp)) {
            if (state.biometric != BiometricKind.None) ListRow(stringResource(if (state.biometric == BiometricKind.Face) Res.string.ready_biometric_face else Res.string.ready_biometric), stringResource(Res.string.ready_biometric_text), leading = { ArchTile(KanzIcon.Fingerprint, Tone.White) })
            ListRow(stringResource(Res.string.ready_alerts), stringResource(Res.string.ready_alerts_text), leading = { ArchTile(KanzIcon.Bell, Tone.White) })
        }
    }
}

// ---- 06 Unlock ----

data class UnlockState(val name: String = "", val biometric: Boolean = false, val kind: BiometricKind = BiometricKind.None)
sealed interface UnlockEvent { data object Opened : UnlockEvent; data object ForgotPin : UnlockEvent }

class UnlockViewModel(private val session: SessionRepository) : ViewModel() {
    val state: StateFlow<UnlockState> = session.state.map { s -> val u = s.userOrNull; UnlockState(u?.name.orEmpty(), u?.hasBiometric == true && session.biometricKind != BiometricKind.None, session.biometricKind) }.stateIn(viewModelScope, SharingStarted.Eagerly, UnlockState())
    suspend fun check(pin: String) = session.checkPin(pin)
    suspend fun waitSeconds() = session.waitSeconds()
    /** Reading the secret needs the fingerprint, so having it proves the person is here. */
    suspend fun biometrics(prompt: String) = session.biometricApproval(prompt) != null
    fun onEvent(event: UnlockEvent) { when (event) { UnlockEvent.Opened -> session.unlock(); UnlockEvent.ForgotPin -> viewModelScope.launch { session.signOut() } } }
}

@Composable
fun UnlockScreen(onForgot: () -> Unit) {
    val vm = koinViewModel<UnlockViewModel>(); val state by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope(); val reduce = LocalReduceMotion.current
    StatusBarIcons(light = true)
    val grow = remember { Animatable(0f) }; var forgot by remember { mutableStateOf(false) }; var asking by remember { mutableStateOf(false) }
    // The avatar arch grows over the screen, then home is underneath.
    suspend fun open() { if (!reduce) grow.animateTo(1f, tween(KanzMotion.Hero, easing = KanzMotion.Emphasized)); vm.onEvent(UnlockEvent.Opened) }
    val prompt = stringResource(Res.string.unlock_biometric) + "\n" + stringResource(Res.string.use_pin)
    fun fingerprint() { if (!asking) { asking = true; scope.launch { if (vm.biometrics(prompt)) open(); asking = false } } }
    LaunchedEffect(state.biometric) { if (state.biometric) { delay(300); fingerprint() } }
    val hour = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour
    val greeting = stringResource(if (hour in 4..11) Res.string.morning else if (hour in 12..16) Res.string.afternoon else Res.string.evening, firstName(state.name))
    BoxWithConstraints(Modifier.fillMaxSize().kanzHero().starPattern(560.dp, (-74).dp, (-60).dp, 0.11f)) {
        val height = maxHeight; val small = height < 760.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height).topInset(if (small) 0.dp else 50.dp).padding(horizontal = 20.dp).padding(bottom = 24.dp + bottomInset()), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.graphicsLayer { val s = 1f + grow.value * 22f; scaleX = s; scaleY = s }) {
                MyAvatar(state.name, size = 84.dp, fontSize = 26)
                // A picture turns into the plain arch while it grows.
                if (LocalMyPhoto.current != null) Box(Modifier.size(84.dp).graphicsLayer { alpha = (grow.value * 5f).coerceAtMost(1f) }.background(KanzColors.Saffron, KanzShapes.arch(84.dp)))
            }
            Text(greeting, Modifier.padding(top = 22.dp, bottom = 6.dp).graphicsLayer { alpha = 1f - grow.value }.semantics { heading() }, Color.White, style = Kanz.type.tabTitle, textAlign = TextAlign.Center)
            Text(stringResource(Res.string.pin_enter), Modifier.padding(bottom = if (small) 16.dp else 34.dp), Color.White, style = Kanz.type.body)
            PinEntry("", vm::check, vm::waitSeconds, Color.White, KanzColors.Saffron, 68.dp, header = false) { scope.launch { open() } }
            Row(Modifier.fillMaxWidth().padding(top = 22.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (state.biometric) Row(Modifier.press(onDark = true) { fingerprint() }.heightIn(min = 52.dp).background(Color(0x6B1C040A), RoundedCornerShape(26.dp)).padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    KanzIcon(KanzIcon.Fingerprint, size = 22.dp, tint = Color.White); Text(stringResource(if (state.kind == BiometricKind.Face) Res.string.use_face else Res.string.use_fingerprint), color = Color.White, style = Kanz.type.label)
                } else Spacer(Modifier.width(1.dp))
                TextAction(stringResource(Res.string.forgot_pin), { forgot = true }, Modifier.heightIn(min = 52.dp), Color.White, Kanz.type.label)
            }
        }
    }
    if (forgot) ConfirmSheet(stringResource(Res.string.forgot_pin), stringResource(Res.string.forgot_pin_text), stringResource(Res.string.sign_in), { forgot = false; onForgot(); vm.onEvent(UnlockEvent.ForgotPin) }, { forgot = false })
}
