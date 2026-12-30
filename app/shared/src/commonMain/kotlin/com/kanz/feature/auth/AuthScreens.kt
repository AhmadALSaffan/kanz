package com.kanz.feature.auth

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.kanz.core.ErrorCode
import com.kanz.core.Rules
import com.kanz.designsystem.*
import com.kanz.domain.code
import com.kanz.domain.isConnection
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AuthFlow(onLanguage: (AppLanguage) -> Unit, startAtSignIn: Boolean) {
    val vm = koinViewModel<AuthViewModel>(); val state by vm.state.collectAsStateWithLifecycle()
    val nav = rememberNavController(); val messages = LocalMessages.current; val changed = stringResource(Res.string.password_changed)
    LaunchedEffect(Unit) { if (startAtSignIn && nav.previousBackStackEntry == null) nav.navigate(Route.SignIn) }
    LaunchedEffect(Unit) { vm.effects.collect { when (it) {
        AuthEffect.ToCode -> nav.navigate(Route.EmailCode)
        AuthEffect.ToReset -> nav.navigate(Route.ResetPassword)
        AuthEffect.PasswordChanged -> { nav.popBackStack(Route.SignIn, false); messages.show(changed) }
    } } }
    fun go(route: Route) { vm.onEvent(AuthEvent.Moved); nav.navigate(route) }
    val back: () -> Unit = { vm.onEvent(AuthEvent.Moved); nav.popBackStack() }
    KanzNavHost(nav, Route.Welcome) {
        screen<Route.Welcome> { WelcomeScreen(state, vm::onEvent, onLanguage, { go(Route.SignUp) }, { go(Route.SignIn) }) }
        screen<Route.SignUp> { SignUpScreen(state, vm::onEvent, back) }
        screen<Route.EmailCode> { CodeScreen(state, vm::onEvent, back) }
        screen<Route.SignIn> { SignInScreen(state, vm::onEvent, back) { go(Route.ForgotPassword) } }
        screen<Route.ForgotPassword> { ForgotScreen(state, vm::onEvent, back) }
        screen<Route.ResetPassword> { ResetScreen(state, vm::onEvent, back) }
    }
}

// ---- 01 Welcome ----

@Composable
private fun WelcomeScreen(state: AuthState, on: (AuthEvent) -> Unit, onLanguage: (AppLanguage) -> Unit, onSignUp: () -> Unit, onSignIn: () -> Unit) {
    StatusBarIcons(light = true)
    val reduce = LocalReduceMotion.current; val language = LocalLanguage.current
    val turn = remember { Animatable(if (reduce) 1f else 0f) }; val hole = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { turn.animateTo(1f, KanzMotion.playful()) }
    LaunchedEffect(Unit) { if (!reduce) { kotlinx.coroutines.delay(260); hole.animateTo(1f, tween(KanzMotion.Base)) } }
    val problem = state.configProblem
    BoxWithConstraints(Modifier.fillMaxSize().kanzHero().starPattern(620.dp, (-104).dp, (-40).dp, 0.13f)) {
        val height = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height).topInset().padding(horizontal = 20.dp).padding(bottom = 24.dp + bottomInset())) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Logo(40.dp); Text(stringResource(Res.string.app_name), color = Color.White, style = Kanz.type.section.copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)) }
                Box(Modifier.press(onDark = true) { onLanguage(language.other) }.height(44.dp).background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp)).padding(horizontal = 18.dp), Alignment.Center) {
                    Text(if (language == AppLanguage.Arabic) "English" else "العربية", color = Color.White, style = Kanz.type.label.copy(fontFamily = LocalOtherFont.current))
                }
            }
            Box(Modifier.fillMaxWidth().padding(top = if (height > 760.dp) 92.dp else 24.dp), Alignment.Center) { WelcomeStar(if (height > 640.dp) 250.dp else 170.dp, turn.value, hole.value) }
            Spacer(Modifier.height(32.dp)); Spacer(Modifier.weight(1f))
            Column(Modifier.appear(4, 16f, 60).padding(bottom = 32.dp), Arrangement.spacedBy(14.dp)) {
                Text(stringResource(Res.string.welcome_title), Modifier.semantics { heading() }, Color.White, style = Kanz.type.welcome)
                Text(stringResource(Res.string.welcome_text), color = Color.White, style = Kanz.type.body.copy(fontSize = 16.sp, lineHeight = 25.sp, fontWeight = FontWeight.Light))
                Text(stringResource(Res.string.concept_line), color = Color.White.copy(alpha = 0.8f), style = Kanz.type.caption)
            }
            val shownProblem = problem ?: state.problem
            Column(Modifier.appear(5, 16f, 60), Arrangement.spacedBy(10.dp)) {
                if (shownProblem != null) Row(Modifier.fillMaxWidth().background(KanzColors.Deep.copy(alpha = 0.42f), KanzShapes.Field).padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp)) {
                    KanzIcon(KanzIcon.Wifi, tint = KanzColors.Saffron); Text(problemText(shownProblem)!!, color = Color.White, style = Kanz.type.caption)
                }
                if (problem != null) KanzButton(stringResource(Res.string.retry), { on(AuthEvent.LoadConfig) }, look = ButtonLook.White)
                else {
                    val open = state.config?.signUpOpen != false
                    if (open) KanzButton(stringResource(Res.string.open_account), onSignUp, look = ButtonLook.White)
                    else Text(stringResource(Res.string.sign_up_closed), Modifier.padding(bottom = 6.dp), Color.White, style = Kanz.type.caption)
                    if (state.config?.demoAvailable == true) KanzButton(stringResource(Res.string.try_demo), { on(AuthEvent.Demo) }, look = if (open) ButtonLook.Dark else ButtonLook.White, loading = state.demoBusy)
                    KanzButton(stringResource(Res.string.have_account), onSignIn, look = ButtonLook.Glass)
                }
            }
        }
    }
}

// ---- 02 Sign up ----

@Composable
fun FormTitle(title: String, text: String, modifier: Modifier = Modifier) = Column(modifier.padding(top = 28.dp, bottom = 26.dp), Arrangement.spacedBy(6.dp)) {
    Text(title, Modifier.semantics { heading() }, style = Kanz.type.title); Text(text, color = KanzColors.Subtle, style = Kanz.type.body.copy(lineHeight = 23.sp))
}
@Composable
private fun EmailField(state: AuthState, on: (AuthEvent) -> Unit, ime: ImeAction = ImeAction.Next, onDone: () -> Unit = {}) =
    KanzField(stringResource(Res.string.email), state.email, { on(AuthEvent.Email(it)) }, error = stringResource(Res.string.error_email).takeIf { !Rules.isEmail(state.email.trim()) }, keyboard = KeyboardType.Email, ltr = true, content = ContentType.EmailAddress, ime = ime, onDone = onDone, max = 254)

@Composable
private fun SignUpScreen(state: AuthState, on: (AuthEvent) -> Unit, onBack: () -> Unit) {
    StatusBarIcons(light = false)
    Page(top = { Column { TopBar(stringResource(Res.string.open_account_bar), onBack); Steps(1, modifier = Modifier.padding(top = 20.dp)) } }, bottom = {
        ErrorPanel(problemText(state.problem))
        KanzButton(stringResource(Res.string.send_code), { on(AuthEvent.SignUp) }, look = ButtonLook.Ink, enabled = state.canSignUp || state.busy, loading = state.busy)
    }) {
        FormTitle(stringResource(Res.string.sign_up_title), stringResource(Res.string.sign_up_text))
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            KanzField(stringResource(Res.string.full_name), state.name, { on(AuthEvent.Name(it)) }, error = stringResource(Res.string.error_name).takeIf { !Rules.isName(state.name) }, capitalization = KeyboardCapitalization.Words, content = ContentType.PersonFullName, max = Rules.NAME_MAX)
            EmailField(state, on)
            KanzField(stringResource(Res.string.password), state.password, { on(AuthEvent.Password(it)) }, error = stringResource(Res.string.error_password).takeIf { !Rules.isPassword(state.password) }, hint = stringResource(Res.string.password_hint), password = true, content = ContentType.NewPassword, ime = ImeAction.Done)
        }
        Row(Modifier.padding(top = 26.dp).fillMaxWidth().heightIn(min = 44.dp).press(role = Role.Checkbox) { on(AuthEvent.Agree(!state.agreed)) }.semantics(mergeDescendants = true) { toggleableState = if (state.agreed) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off }, Arrangement.spacedBy(12.dp)) {
            ArchCheck(state.agreed, size = 22.dp); Text(stringResource(Res.string.agree_terms), style = Kanz.type.label.copy(lineHeight = 21.sp))
        }
    }
}

// ---- 03 Email code ----

@Composable
private fun CodeScreen(state: AuthState, on: (AuthEvent) -> Unit, onBack: () -> Unit) {
    val shake = rememberShake(); LaunchedEffect(state.wrongCode) { if (state.wrongCode > 0) shake.shake() }
    Page(top = { Column { TopBar(stringResource(Res.string.open_account_bar), onBack); Steps(2, modifier = Modifier.padding(top = 20.dp)) } }, bottom = {
        Keypad({ on(AuthEvent.Digit(it)) }, { on(AuthEvent.DeleteDigit) }, keyHeight = 62.dp, enabled = !state.busy)
    }) {
        FormTitle(stringResource(Res.string.code_title), stringResource(Res.string.code_sent_to) + " " + KanzMoney.ltr(state.email.trim()))
        CodeBoxes(state.code, Rules.EMAIL_CODE_LENGTH, shake)
        ErrorPanel(problemText(state.problem), Modifier.padding(top = 18.dp))
        ResendLine(state, state.busy) { on(AuthEvent.Resend) }
    }
}
@Composable
private fun ResendLine(state: AuthState, busy: Boolean, onResend: () -> Unit) = Box(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 44.dp), Alignment.Center) {
    if (busy) Text(stringResource(Res.string.code_checking), color = KanzColors.Subtle, style = Kanz.type.label)
    else if (state.resendIn > 0) Text(stringResource(Res.string.code_new_in, waitText(state.resendIn.toLong())), color = KanzColors.Subtle, style = Kanz.type.label)
    else TextAction(stringResource(Res.string.code_new), onResend, color = KanzColors.Pomegranate, style = Kanz.type.label.copy(fontWeight = FontWeight.Medium))
}

// ---- Sign in and password reset (not in the handoff, built from its parts) ----

@Composable
private fun SignInScreen(state: AuthState, on: (AuthEvent) -> Unit, onBack: () -> Unit, onForgot: () -> Unit) {
    StatusBarIcons(light = false)
    Page(top = { TopBar(stringResource(Res.string.sign_in), onBack) }, bottom = {
        ErrorPanel(problemText(state.problem))
        KanzButton(stringResource(Res.string.sign_in), { on(AuthEvent.SignIn) }, enabled = state.canSignIn || state.busy, loading = state.busy)
    }) {
        FormTitle(stringResource(Res.string.sign_in_title), stringResource(Res.string.sign_in_text))
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            EmailField(state, on)
            KanzField(stringResource(Res.string.password), state.password, { on(AuthEvent.Password(it)) }, password = true, content = ContentType.Password, ime = ImeAction.Done, onDone = { on(AuthEvent.SignIn) })
        }
        TextAction(stringResource(Res.string.forgot_password), onForgot, Modifier.padding(top = 8.dp), KanzColors.Pomegranate, Kanz.type.label.copy(fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun ForgotScreen(state: AuthState, on: (AuthEvent) -> Unit, onBack: () -> Unit) = Page(top = { TopBar(stringResource(Res.string.forgot_password), onBack) }, bottom = {
    ErrorPanel(problemText(state.problem))
    KanzButton(stringResource(Res.string.send_code), { on(AuthEvent.Forgot) }, enabled = Rules.isEmail(state.email.trim()), loading = state.busy)
}) {
    FormTitle(stringResource(Res.string.forgot_title), stringResource(Res.string.forgot_text))
    EmailField(state, on, ImeAction.Done) { on(AuthEvent.Forgot) }
}

@Composable
private fun ResetScreen(state: AuthState, on: (AuthEvent) -> Unit, onBack: () -> Unit) = Page(top = { TopBar(stringResource(Res.string.forgot_password), onBack) }, bottom = {
    ErrorPanel(problemText(state.problem))
    KanzButton(stringResource(Res.string.change_password), { on(AuthEvent.Reset) }, enabled = state.canReset || state.busy, loading = state.busy)
}) {
    FormTitle(stringResource(Res.string.reset_title), stringResource(Res.string.reset_text) + " " + KanzMoney.ltr(state.email.trim()))
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        KanzField(stringResource(Res.string.code), state.code, { on(AuthEvent.Code(it)) }, keyboard = KeyboardType.NumberPassword, ltr = true, content = ContentType.SmsOtpCode)
        KanzField(stringResource(Res.string.new_password), state.newPassword, { on(AuthEvent.NewPassword(it)) }, error = stringResource(Res.string.error_password).takeIf { !Rules.isPassword(state.newPassword) }, hint = stringResource(Res.string.password_hint), password = true, content = ContentType.NewPassword, ime = ImeAction.Done)
    }
    ResendLine(state, false) { on(AuthEvent.ResendReset) }
}
