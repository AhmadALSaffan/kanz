package com.kanz.feature.common

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kanz.core.Approval
import com.kanz.core.Rules
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.resources.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Asks the person to approve: first with the fingerprint when it is on, otherwise with the PIN. */
class Approver(private val session: SessionRepository) {
    internal var waiting by mutableStateOf<CompletableDeferred<Approval?>?>(null); private set
    var prompt = ""
    val usesBiometrics get() = session.state.value.userOrNull?.hasBiometric == true && session.biometricKind != BiometricKind.None
    val kind get() = session.biometricKind
    /** Null when the person changed their mind. */
    suspend fun ask(pinOnly: Boolean = false): Approval? {
        if (waiting != null) return null
        if (usesBiometrics && !pinOnly) session.biometricApproval(prompt)?.let { return it }
        val answer = CompletableDeferred<Approval?>(); waiting = answer
        return try { answer.await() } finally { waiting = null }
    }
    internal fun answer(approval: Approval?) { waiting?.complete(approval) }
    internal suspend fun check(pin: String) = session.checkPin(pin)
    internal suspend fun waitSeconds() = session.waitSeconds()
}
val LocalApprover = staticCompositionLocalOf<Approver> { error("No approver") }

@Composable
fun ApprovalHost(approver: Approver) {
    approver.prompt = stringResource(Res.string.approve_biometric) + "\n" + stringResource(Res.string.use_pin)
    if (approver.waiting != null) KanzSheet({ approver.answer(null) }) {
        PinEntry(stringResource(Res.string.approve_title), approver::check, approver::waitSeconds, KanzColors.Ink, KanzColors.Pomegranate) { approver.answer(Approval(pin = it)) }
    }
}

/** Title, four dots, message and keypad. The fourth digit checks itself. */
@Composable
fun ColumnScope.PinEntry(title: String, check: suspend (String) -> PinCheck, waitSeconds: suspend () -> Long, color: androidx.compose.ui.graphics.Color, dots: androidx.compose.ui.graphics.Color, keyHeight: androidx.compose.ui.unit.Dp = 60.dp, header: Boolean = true, onRight: (String) -> Unit) {
    val scope = rememberCoroutineScope(); val haptics = LocalHapticFeedback.current; val shake = rememberShake()
    var pin by remember { mutableStateOf("") }; var left by remember { mutableStateOf<Int?>(null) }; var wait by remember { mutableStateOf(0L) }; var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { wait = waitSeconds() }
    LaunchedEffect(wait) { if (wait > 0) { delay(1_000); wait -= 1; if (wait == 0L) left = null } }
    if (header) Text(title, Modifier.fillMaxWidth(), color, style = Kanz.type.section, textAlign = TextAlign.Center)
    Column(Modifier.fillMaxWidth().padding(top = if (header) 24.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PinDots(pin.length, shake, dots)
        val message = when { wait > 0 -> stringResource(Res.string.pin_wait, waitText(wait)); left != null -> stringResource(Res.string.err_pin_wrong, left.toString()); else -> "" }
        Box(Modifier.heightIn(min = 58.dp).padding(horizontal = 20.dp), Alignment.Center) { Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, if (color == KanzColors.Ink) KanzColors.Pomegranate else color, style = Kanz.type.label, textAlign = TextAlign.Center) }
    }
    if (!header) Spacer(Modifier.weight(1f))
    Keypad({ digit ->
        if (busy || wait > 0 || pin.length >= Rules.PIN_LENGTH) return@Keypad
        pin += digit; left = null
        if (pin.length == Rules.PIN_LENGTH) { busy = true; scope.launch {
            when (val r = check(pin)) {
                PinCheck.Right -> { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onRight(pin) }
                is PinCheck.Wrong -> { shake.shake(); left = r.left; delay(340); pin = "" }
                is PinCheck.Wait -> { shake.shake(); wait = r.seconds; delay(340); pin = "" }
            }
            busy = false
        } }
    }, { pin = pin.dropLast(1) }, keyHeight = keyHeight, color = color, enabled = wait == 0L)
}

/** The button that ends every payment. Two quick taps still ask only once. */
@Composable
fun ApproveButton(onApproved: (Approval) -> Unit, modifier: Modifier = Modifier, text: String? = null, look: ButtonLook = ButtonLook.Pomegranate, enabled: Boolean = true, busy: Boolean = false, offline: Boolean = false) {
    val approver = LocalApprover.current; val scope = rememberCoroutineScope()
    val label = text ?: stringResource(if (!approver.usesBiometrics) Res.string.confirm_pin else if (approver.kind == BiometricKind.Face) Res.string.confirm_face else Res.string.confirm_fingerprint)
    if (offline) Text(stringResource(Res.string.offline_actions), Modifier.fillMaxWidth(), KanzColors.Subtle, style = Kanz.type.caption, textAlign = TextAlign.Center)
    KanzButton(label, { scope.launch { approver.ask()?.let(onApproved) } }, modifier, look, if (approver.usesBiometrics) KanzIcon.Fingerprint else KanzIcon.Lock, enabled && !offline, busy)
}
