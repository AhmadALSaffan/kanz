package com.kanz.feature.profile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.feature.auth.*
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.StatusBarIcons
import com.kanz.platform.canBlockScreenshots
import com.kanz.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

// ---- 37 Security ----

data class SecurityState(val user: UserDto? = null, val kind: BiometricKind = BiometricKind.None, val settings: AppSettings = AppSettings("en"), val devices: List<SessionDto>? = null, val problem: Problem? = null, val busy: Boolean = false) { val biometric get() = user?.hasBiometric == true && kind != BiometricKind.None }
sealed interface SecurityEvent { data object Refresh : SecurityEvent; data class BiometricOn(val approval: Approval, val prompt: String) : SecurityEvent; data object BiometricOff : SecurityEvent; data class HideOnOpen(val on: Boolean) : SecurityEvent; data class Screenshots(val block: Boolean) : SecurityEvent; data class RemoveDevice(val id: String) : SecurityEvent; data object SignOutEverywhere : SecurityEvent }
class SecurityViewModel(private val session: SessionRepository, private val settings: SettingsRepository) : ViewModel() {
    private val form = MutableStateFlow(SecurityState(kind = session.biometricKind))
    val state: StateFlow<SecurityState> = combine(form, session.state, settings.settings) { f, s, p -> f.copy(user = s.userOrNull, settings = p) }.stateIn(viewModelScope, SharingStarted.Eagerly, form.value)
    fun onEvent(event: SecurityEvent) { when (event) {
        SecurityEvent.Refresh -> viewModelScope.launch { val r = session.sessions(); form.update { it.copy(devices = r.valueOrNull ?: it.devices, problem = r.problemOrNull) } }
        is SecurityEvent.BiometricOn -> work { session.enableBiometrics(event.approval, event.prompt) }; SecurityEvent.BiometricOff -> work { session.disableBiometrics() }
        is SecurityEvent.HideOnOpen -> viewModelScope.launch { settings.change { it.copy(hideOnOpen = event.on, hideAmounts = event.on) } }
        is SecurityEvent.Screenshots -> viewModelScope.launch { settings.change { it.copy(blockScreenshots = event.block) } }
        is SecurityEvent.RemoveDevice -> work { session.removeSession(event.id).also { it.onOk { form.update { s -> s.copy(devices = s.devices?.filter { d -> d.id != event.id }) } } } }
        SecurityEvent.SignOutEverywhere -> work { session.signOutEverywhere() }
    } }
    private fun work(run: suspend () -> Outcome<*>) { if (form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = run(); form.update { it.copy(busy = false, problem = r.problemOrNull) } } }
}

@Composable
fun SecurityScreen(go: Navigator) {
    val vm = koinViewModel<SecurityViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent; val approver = LocalApprover.current; val scope = rememberCoroutineScope(); var locking by remember { mutableStateOf(false) }; val prompt = stringResource(Res.string.approve_biometric) + "\n" + stringResource(Res.string.use_pin)
    StatusBarIcons(light = false); RefreshOnResume { on(SecurityEvent.Refresh) }; val u = state.user ?: return; val name = stringResource(if (state.kind == BiometricKind.Face) Res.string.face_id else Res.string.fingerprint)
    Page(top = { TopBar(stringResource(Res.string.security), go::back) }, bottom = { ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.lock_account), { locking = true }, look = ButtonLook.Peach, icon = KanzIcon.Lock) }) {
        Row(Modifier.fillMaxWidth().padding(top = 24.dp).clip(KanzShapes.NavBar).kanzPalm().starPattern(260.dp, 190.dp, (-60).dp, 0.13f).padding(22.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            ArchTile(KanzIcon.Shield, Tone.Saffron, size = 66.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) { Text(stringResource(if (state.biometric) Res.string.protected else if (state.kind == BiometricKind.None) Res.string.protect_pin_only else Res.string.protect_more), color = Color.White, style = Kanz.type.section.copy(fontSize = 18.sp)); Text(if (state.biometric) stringResource(Res.string.protected_text, name) else stringResource(if (state.kind == BiometricKind.None) Res.string.protect_pin_only_text else Res.string.protect_more_text), color = KanzColors.Mint, style = Kanz.type.caption) }
        }
        SectionHeader(stringResource(Res.string.signing_in))
        Column(Modifier.fillMaxWidth().background(KanzColors.Mist, KanzShapes.Card).padding(16.dp), Arrangement.spacedBy(14.dp)) {
            if (state.kind != BiometricKind.None) SwitchRow(name, stringResource(Res.string.fingerprint_text), state.biometric, { if (it) scope.launch { approver.ask(pinOnly = true)?.let { a -> on(SecurityEvent.BiometricOn(a, prompt)) } } else on(SecurityEvent.BiometricOff) }, KanzIcon.Fingerprint, Tone.White, !state.busy)
            SwitchRow(stringResource(Res.string.hide_balances), stringResource(Res.string.hide_balances_text), state.settings.hideOnOpen, { on(SecurityEvent.HideOnOpen(it)) }, KanzIcon.Eye, Tone.White)
            if (canBlockScreenshots) SwitchRow(stringResource(Res.string.block_screenshots), stringResource(Res.string.block_screenshots_text), state.settings.blockScreenshots, { on(SecurityEvent.Screenshots(it)) }, KanzIcon.Lock, Tone.White)
            ListRow(stringResource(Res.string.change_pin), u.pinChangedAt?.let { stringResource(Res.string.last_changed, dayLabel(it.localDate())) }, onClick = { go.to(Route.ChangePin) }, leading = { ArchTile(KanzIcon.Key, Tone.White) }) { RowChevron() }
        }
        SectionHeader(stringResource(Res.string.your_devices)); val devices = state.devices
        if (devices == null) PlaceholderRows(1) else Rows { devices.sortedByDescending { it.current }.forEachIndexed { i, d -> key(d.id) { ListRow(if (d.current) stringResource(Res.string.this_phone) else d.device, if (d.current) stringResource(Res.string.list_two, d.device, stringResource(Res.string.active_now)) else stringResource(Res.string.last_seen, dateTime(d.lastSeen)), Modifier.appear(i), leading = { ArchTile(KanzIcon.Phone, if (d.current) Tone.Mint else Tone.Mist) }) { if (!d.current) TextAction(stringResource(Res.string.remove), { on(SecurityEvent.RemoveDevice(d.id)) }, color = KanzColors.Pomegranate, style = Kanz.type.bodyStrong) } } } }
    }
    if (locking) ConfirmSheet(stringResource(Res.string.sign_out_all), stringResource(Res.string.sign_out_all_text), stringResource(Res.string.lock_account), { locking = false; on(SecurityEvent.SignOutEverywhere) }, { locking = false })
}

// ---- Change PIN and password (not in the handoff) ----

class ChangePinViewModel(private val session: SessionRepository) : ViewModel() {
    val old = MutableStateFlow<String?>(null); private val done = Channel<Unit>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    private val logic = NewPinLogic(viewModelScope) { new -> session.changePin(old.value.orEmpty(), new).also { it.onOk { done.send(Unit) } } }
    val state = logic.state
    suspend fun check(pin: String) = session.checkPin(pin); suspend fun waitSeconds() = session.waitSeconds()
    fun oldPin(pin: String) { old.value = pin }
    fun onEvent(event: NewPinEvent) { when (event) { is NewPinEvent.Digit -> logic.digit(event.value); NewPinEvent.Delete -> logic.delete(); NewPinEvent.StartAgain -> logic.startAgain(); NewPinEvent.SignOut -> Unit } }
}
@Composable
fun ChangePinScreen(go: Navigator) {
    val vm = koinViewModel<ChangePinViewModel>(); val old by vm.old.collectAsStateWithLifecycle(); val state by vm.state.collectAsStateWithLifecycle(); val messages = LocalMessages.current; val changed = stringResource(Res.string.pin_changed); StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { messages.show(changed); go.back() } }
    if (old == null) Column(Modifier.fillMaxSize().background(Color.White).topInset().padding(horizontal = 20.dp).padding(bottom = 24.dp + bottomInset())) { TopBar(stringResource(Res.string.change_pin), go::back); Spacer(Modifier.height(60.dp)); PinEntry(stringResource(Res.string.pin_old), vm::check, vm::waitSeconds, KanzColors.Ink, KanzColors.Pomegranate) { vm.oldPin(it) } }
    else NewPinContent(state, stringResource(Res.string.change_pin), { if (state.first != null) vm.onEvent(NewPinEvent.StartAgain) else go.back() }, vm::onEvent)
}

data class PasswordState(val old: String = "", val new: String = "", val busy: Boolean = false, val problem: Problem? = null) { val valid get() = old.isNotEmpty() && Rules.isPassword(new) }
sealed interface PasswordEvent { data class Old(val text: String) : PasswordEvent; data class New(val text: String) : PasswordEvent; data object Save : PasswordEvent }
class PasswordViewModel(private val session: SessionRepository) : ViewModel() {
    private val _state = MutableStateFlow(PasswordState()); val state = _state.asStateFlow(); private val done = Channel<Unit>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    fun onEvent(event: PasswordEvent) { when (event) {
        is PasswordEvent.Old -> _state.update { it.copy(old = event.text) }; is PasswordEvent.New -> _state.update { it.copy(new = event.text) }
        PasswordEvent.Save -> { val s = _state.value; if (!s.valid || s.busy) return; _state.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = session.changePassword(s.old, s.new); _state.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { done.send(Unit) } } }
    } }
}
@Composable
fun PasswordScreen(go: Navigator) {
    val vm = koinViewModel<PasswordViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val messages = LocalMessages.current; val saved = stringResource(Res.string.saved); StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { messages.show(saved); go.back() } }
    Page(top = { TopBar(stringResource(Res.string.change_password), go::back) }, bottom = { ErrorPanel(if (state.problem?.code == ErrorCode.BAD_CREDENTIALS) stringResource(Res.string.err_wrong_password) else problemText(state.problem)); KanzButton(stringResource(Res.string.save), { vm.onEvent(PasswordEvent.Save) }, enabled = state.valid, loading = state.busy) }) {
        Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(20.dp)) { KanzField(stringResource(Res.string.current_password), state.old, { vm.onEvent(PasswordEvent.Old(it)) }, password = true, max = Rules.PASSWORD_MAX); KanzField(stringResource(Res.string.new_password), state.new, { vm.onEvent(PasswordEvent.New(it)) }, error = stringResource(Res.string.error_password).takeIf { !Rules.isPassword(state.new) }, hint = stringResource(Res.string.password_hint), password = true, max = Rules.PASSWORD_MAX, ime = ImeAction.Done) }
    }
}
