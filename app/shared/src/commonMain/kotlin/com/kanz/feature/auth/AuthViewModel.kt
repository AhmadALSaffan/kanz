package com.kanz.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kanz.core.*
import com.kanz.domain.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class AuthState(
    val config: AuthConfig? = null, val configProblem: Problem? = null,
    val name: String = "", val email: String = "", val password: String = "", val agreed: Boolean = false,
    val code: String = "", val resendIn: Int = 0, val newPassword: String = "",
    val busy: Boolean = false, val demoBusy: Boolean = false, val problem: Problem? = null, val wrongCode: Int = 0,
) {
    val canSignUp get() = Rules.isName(name) && Rules.isEmail(email.trim()) && Rules.isPassword(password) && agreed && !busy
    val canSignIn get() = Rules.isEmail(email.trim()) && password.isNotEmpty() && !busy
    val canReset get() = code.length == Rules.EMAIL_CODE_LENGTH && Rules.isPassword(newPassword) && !busy
}

sealed interface AuthEvent {
    data object LoadConfig : AuthEvent
    data class Name(val value: String) : AuthEvent
    data class Email(val value: String) : AuthEvent
    data class Password(val value: String) : AuthEvent
    data class NewPassword(val value: String) : AuthEvent
    data class Agree(val on: Boolean) : AuthEvent
    data class Digit(val value: Char) : AuthEvent
    data object DeleteDigit : AuthEvent
    data class Code(val value: String) : AuthEvent
    data object SignUp : AuthEvent
    data object Resend : AuthEvent
    data object SignIn : AuthEvent
    data object Demo : AuthEvent
    data object Forgot : AuthEvent
    data object ResendReset : AuthEvent
    data object Reset : AuthEvent
    /** Clears messages when the person moves to another screen. */
    data object Moved : AuthEvent
}

sealed interface AuthEffect { data object ToCode : AuthEffect; data object ToReset : AuthEffect; data object PasswordChanged : AuthEffect }

/** Opening an account, signing in and resetting a password. Success changes the session, and the app follows it. */
class AuthViewModel(private val session: SessionRepository) : ViewModel() {
    private val _state = MutableStateFlow(AuthState())
    val state: StateFlow<AuthState> = _state.asStateFlow()
    private val _effects = Channel<AuthEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()
    private var countdown: Job? = null

    init { onEvent(AuthEvent.LoadConfig) }

    fun onEvent(event: AuthEvent) {
        val s = _state.value
        when (event) {
            AuthEvent.LoadConfig -> viewModelScope.launch { when (val r = session.config()) { is Outcome.Ok -> _state.update { it.copy(config = r.value, configProblem = null) }; is Outcome.Failed -> _state.update { it.copy(configProblem = r.problem) } } }
            is AuthEvent.Name -> _state.update { it.copy(name = event.value.take(Rules.NAME_MAX)) }
            is AuthEvent.Email -> _state.update { it.copy(email = event.value, problem = null) }
            is AuthEvent.Password -> _state.update { it.copy(password = event.value, problem = null) }
            is AuthEvent.NewPassword -> _state.update { it.copy(newPassword = event.value, problem = null) }
            is AuthEvent.Agree -> _state.update { it.copy(agreed = event.on) }
            is AuthEvent.Digit -> if (!s.busy && s.code.length < Rules.EMAIL_CODE_LENGTH) { _state.update { it.copy(code = it.code + event.value, problem = null) }; if (_state.value.code.length == Rules.EMAIL_CODE_LENGTH) verify() }
            AuthEvent.DeleteDigit -> if (!s.busy) _state.update { it.copy(code = it.code.dropLast(1), problem = null) }
            is AuthEvent.Code -> _state.update { it.copy(code = event.value.filter { c -> c in '0'..'9' }.take(Rules.EMAIL_CODE_LENGTH), problem = null) }
            AuthEvent.SignUp -> if (s.canSignUp) run({ session.signUp(s.name, s.email, s.password) }) { count(it); _state.update { a -> a.copy(code = "") }; _effects.trySend(AuthEffect.ToCode) }
            AuthEvent.Resend -> if (s.resendIn == 0) run({ session.resendCode(s.email) }) { count(it); _state.update { a -> a.copy(code = "") } }
            AuthEvent.SignIn -> if (s.canSignIn) run({ session.signIn(s.email, s.password) }) { }
            AuthEvent.Demo -> if (!s.demoBusy) viewModelScope.launch { _state.update { it.copy(demoBusy = true, problem = null) }; val r = session.tryDemo(); _state.update { it.copy(demoBusy = false, problem = r.problemOrNull) } }
            AuthEvent.Forgot -> if (Rules.isEmail(s.email.trim())) run({ session.forgotPassword(s.email) }) { count(it); _state.update { a -> a.copy(code = "", newPassword = "") }; _effects.trySend(AuthEffect.ToReset) }
            AuthEvent.ResendReset -> if (s.resendIn == 0) run({ session.forgotPassword(s.email) }) { count(it) }
            AuthEvent.Reset -> if (s.canReset) run({ session.resetPassword(s.email, s.code, s.newPassword) }) { _state.update { a -> a.copy(password = "", code = "", newPassword = "") }; _effects.trySend(AuthEffect.PasswordChanged) }
            AuthEvent.Moved -> _state.update { it.copy(problem = null) }
        }
    }

    private fun verify() {
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(busy = true, problem = null) }
            val r = session.verifyEmail(s.email, s.code, s.password)
            _state.update { if (r is Outcome.Failed) it.copy(busy = false, problem = r.problem, wrongCode = it.wrongCode + if (r.problem is Problem.Refused) 1 else 0) else it.copy(busy = false) }
            if (r is Outcome.Failed && r.problem is Problem.Refused) { delay(340); _state.update { it.copy(code = "") } }
        }
    }
    private fun <T> run(work: suspend () -> Outcome<T>, done: (T) -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, problem = null) }
        viewModelScope.launch { val r = work(); _state.update { it.copy(busy = false, problem = r.problemOrNull) }; if (r is Outcome.Ok) done(r.value) }
    }
    private fun count(sent: CodeSent) {
        countdown?.cancel()
        countdown = viewModelScope.launch { for (left in sent.resendInSeconds downTo 0) { _state.update { it.copy(resendIn = left) }; if (left > 0) delay(1_000) } }
    }
}
