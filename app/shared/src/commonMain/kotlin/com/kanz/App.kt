package com.kanz

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kanz.designsystem.*
import com.kanz.domain.SessionState
import com.kanz.domain.userOrNull
import com.kanz.feature.auth.*
import com.kanz.feature.common.*
import com.kanz.navigation.MainGraph
import com.kanz.navigation.Visits
import com.kanz.platform.*
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel

private enum class Phase { Loading, Start, NewPin, Ready, Bank }

@Composable
fun App() {
    val vm = koinViewModel<AppViewModel>()
    val state by vm.state.collectAsStateWithLifecycle()
    val photo by vm.photo.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onEvent(AppEvent.WentToBackground) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.onEvent(AppEvent.CameBack) }
    val reduceMotion = rememberReduceMotion(); val messages = remember { Messages() }
    ProvideLanguage(state.settings.language) { KanzTheme(AppLanguage.of(state.settings.language), reduceMotion) {
        CompositionLocalProvider(LocalMessages provides messages, LocalApprover provides vm.approver, LocalMyPhoto provides photo, LocalHideAmounts provides state.settings.hideAmounts) {
            Box(Modifier.fillMaxSize().background(KanzColors.Deep)) {
                if (state.ready) Content(state, vm::onEvent)
                ApprovalHost(vm.approver)
                MessageHost(messages, Modifier.align(Alignment.BottomCenter))
                val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
                if (coverWhenInactive && !lifecycle.isAtLeast(Lifecycle.State.RESUMED) && state.session is SessionState.Open) Cover()
            }
        }
    } }
}

/** Hides balances in the app switcher. */
@Composable
private fun Cover() = Box(Modifier.fillMaxSize().kanzHero(), Alignment.Center) { Logo(84.dp) }

@Composable
private fun Content(state: AppState, on: (AppEvent) -> Unit) {
    val session = state.session
    val visits = viewModel { Visits() }
    LaunchedEffect(session.userOrNull?.id) { delay(10_000); visits.clearEnded() }
    var forgotPin by rememberSaveable { mutableStateOf(false) }
    // After the first unlock the bank stays underneath, so locking again does not lose the place.
    var opened by remember { mutableStateOf(false) }
    val phase = when (session) {
        SessionState.Loading -> Phase.Loading; SessionState.SignedOut -> Phase.Start; is SessionState.NeedsPin -> Phase.NewPin
        is SessionState.Open -> if (session.fresh) Phase.Ready else Phase.Bank
        is SessionState.Locked -> Phase.Bank
    }
    SideEffect { if (session is SessionState.Open) { opened = true; forgotPin = false } else if (session !is SessionState.Locked) opened = false }
    AnimatedContent(phase, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(KanzMotion.Slow)) togetherWith fadeOut(tween(KanzMotion.Fast)) }) { p ->
        val owner = remember { visits.of(session.userOrNull?.id) }
        CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { when (p) {
            Phase.Loading -> Cover()
            Phase.Start -> AuthFlow({ on(AppEvent.Language(it)) }, forgotPin)
            Phase.NewPin -> CreatePinScreen()
            Phase.Ready -> ReadyScreen()
            Phase.Bank -> Box(Modifier.fillMaxSize()) {
                if (opened || session is SessionState.Open) MainGraph(state, on)
                AnimatedVisibility(session is SessionState.Locked, enter = EnterTransition.None, exit = fadeOut(tween(KanzMotion.Base))) {
                    Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { }) { UnlockScreen { forgotPin = true } }
                }
            }
        } }
    }
}
