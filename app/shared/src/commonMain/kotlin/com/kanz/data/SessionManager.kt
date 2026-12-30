package com.kanz.data

import com.kanz.core.*
import com.kanz.domain.*
import com.kanz.platform.*
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One place for who is signed in, the PIN of this phone, and the fingerprint. */
class SessionManager(
    private val api: ApiClient, private val tokenStore: TokenStore, private val vault: Vault, private val biometrics: BiometricLock, private val hasher: PinHasher,
    private val feeds: Feeds, private val phone: Phone, private val settings: SettingsRepository, private val reminders: PhoneReminders, scope: CoroutineScope, private val work: CoroutineDispatcher = Dispatchers.Default,
    private val clock: Clock = Clock.System,
) : SessionRepository {
    private val current = MutableStateFlow<SessionState>(SessionState.Loading)
    override val state: StateFlow<SessionState> = current
    override val biometricKind get() = biometrics.kind
    private val pinCheck = Mutex()
    /** Only between making the PIN and leaving the welcome screen. */
    private var newPin: String? = null
    private val device get() = DeviceInfo(phone.name, phone.platform)
    init { scope.launch { api.sessionEnded.collect { forget() } } }

    override suspend fun start() = withContext(work) {
        val user = vault.get("user")?.let { runCatching { KanzJson.decodeFromString<UserDto>(it) }.getOrNull() }
        current.value = when {
            user == null || tokenStore.tokens == null -> { if (user != null) forget(); SessionState.SignedOut }
            vault.get("pin") == null -> SessionState.NeedsPin(user)
            else -> SessionState.Locked(user)
        }
    }

    override suspend fun config(): Outcome<AuthConfig> = api.get("auth/config")
    override suspend fun signUp(name: String, email: String, password: String): Outcome<CodeSent> = api.post("auth/sign-up", SignUpRequest(name.trim(), email.trim(), password, settings.settings.value.language))
    override suspend fun resendCode(email: String): Outcome<CodeSent> = api.post("auth/resend-code", EmailRequest(email.trim()))
    override suspend fun verifyEmail(email: String, code: String, password: String) = api.post<SignedIn>("auth/verify-email", VerifyEmailRequest(email.trim(), code, password, device)).enter()
    override suspend fun signIn(email: String, password: String) = api.post<SignedIn>("auth/login", LoginRequest(email.trim(), password, device)).enter()
    override suspend fun tryDemo() = api.post<SignedIn>("auth/demo", DemoRequest(device, settings.settings.value.language)).enter()
    override suspend fun forgotPassword(email: String): Outcome<CodeSent> = api.post("auth/forgot-password", EmailRequest(email.trim()))
    override suspend fun resetPassword(email: String, code: String, password: String) = api.send("auth/reset-password", ResetPasswordRequest(email.trim(), code, password))

    private suspend fun Outcome<SignedIn>.enter(): Outcome<Unit> = map { signedIn ->
        withContext(work) {
            forgetData()
            tokenStore.tokens = signedIn.tokens
            keep(signedIn.user)
            current.value = SessionState.NeedsPin(signedIn.user)
        }
    }
    private fun keep(user: UserDto) = vault.put("user", KanzJson.encodeToString(user))
    private fun show(user: UserDto) { keep(user); current.update { when (it) { is SessionState.Open -> it.copy(user = user); is SessionState.Locked -> SessionState.Locked(user); is SessionState.NeedsPin -> SessionState.NeedsPin(user); else -> it } } }

    // ---- PIN ----

    override suspend fun createPin(pin: String): Outcome<Unit> = api.send("me/pin", SetPinRequest(pin)).onOk {
        savePin(pin); refreshUser(); newPin = pin
        current.value.userOrNull?.let { current.value = SessionState.Open(it, fresh = true) }
    }
    override suspend fun changePin(old: String, new: String): Outcome<Unit> = api.send("me/pin", SetPinRequest(new, oldPin = old)).onOk { savePin(new); refreshUser() }
    private suspend fun savePin(pin: String) = withContext(work) { val salt = secureRandom(16); vault.put("pin", Base64.encode(salt) + ":" + Base64.encode(hasher.hash(pin, salt))); vault.remove("pinTries") }

    /** Wrong tries are counted in the vault, so closing the app does not reset them. */
    private fun tries(): Pair<Int, Long> = vault.get("pinTries")?.split(':')?.let { it[0].toInt() to it[1].toLong() } ?: (0 to 0L)
    override suspend fun waitSeconds(): Long = withContext(work) { ((tries().second - clock.now().toEpochMilliseconds() + 999) / 1000).coerceIn(0, 3600) }
    override suspend fun checkPin(pin: String): PinCheck = pinCheck.withLock { withContext(work) {
        val wait = waitSeconds()
        if (wait > 0) return@withContext PinCheck.Wait(wait)
        val saved = vault.get("pin")?.split(':') ?: return@withContext PinCheck.Wrong(0)
        // The try is counted before the check, so stopping the app in between does not give a free one.
        val count = tries().first + 1
        val lock = if (count >= Rules.PIN_TRIES) 60L shl minOf(count - Rules.PIN_TRIES, 6) else 0L
        val seconds = minOf(lock, 3600)
        vault.put("pinTries", "$count:${if (seconds > 0) clock.now().toEpochMilliseconds() + seconds * 1000 else 0}")
        val expected = Base64.decode(saved[1]); val actual = hasher.hash(pin, Base64.decode(saved[0]))
        var difference = expected.size xor actual.size
        for (i in 0 until minOf(expected.size, actual.size)) difference = difference or (expected[i].toInt() xor actual[i].toInt())
        if (difference == 0) { vault.remove("pinTries"); PinCheck.Right } else if (seconds > 0) PinCheck.Wait(seconds) else PinCheck.Wrong(Rules.PIN_TRIES - count)
    } }

    override fun unlock() = current.update { if (it is SessionState.Locked) SessionState.Open(it.user) else it }
    override fun lock() = current.update { if (it is SessionState.Open && !it.fresh) SessionState.Locked(it.user) else it }
    override fun finishWelcome() { newPin = null; current.update { if (it is SessionState.Open) it.copy(fresh = false) else it } }

    // ---- Fingerprint or face ----

    override suspend fun enableBiometrics(approval: Approval?, prompt: String): Outcome<Boolean> = when (val answer = api.post<BiometricSecret>("me/biometric", ApprovalRequest(approval ?: Approval(pin = newPin)))) {
        is Outcome.Failed -> answer
        is Outcome.Ok -> {
            val stored = biometrics.store(answer.value.secret, prompt)
            if (!stored) api.delete("me/biometric")
            refreshUser()
            Outcome.Ok(stored)
        }
    }
    override suspend fun disableBiometrics(): Outcome<Unit> = api.delete("me/biometric").onOk { biometrics.clear(); refreshUser() }
    override suspend fun biometricApproval(prompt: String): Approval? = when (val r = biometrics.read(prompt)) {
        is BiometricLock.Result.Secret -> { withContext(work) { vault.remove("pinTries") }; Approval(biometricSecret = r.value) }
        BiometricLock.Result.Cancelled -> null
        // A new fingerprint was added to the phone, so the old key is gone.
        BiometricLock.Result.Unusable -> { biometrics.clear(); current.value.userOrNull?.let { show(it.copy(hasBiometric = false)) }; api.delete("me/biometric"); null }
    }

    // ---- The user ----

    override suspend fun refreshUser(): Problem? = when (val r = api.get<UserDto>("me")) { is Outcome.Ok -> { withContext(work) { show(r.value) }; null }; is Outcome.Failed -> r.problem }
    override suspend fun updateUser(change: UpdateUserRequest): Outcome<Unit> = api.patch<UserDto>("me", change).map { withContext(work) { show(it) } }
    override suspend fun changePassword(old: String, new: String): Outcome<Unit> = api.send("me/password", ChangePasswordRequest(old, new)).onOk { forget() }
    override suspend fun deleteAccount(password: String): Outcome<Unit> = api.send("me/delete", DeleteUserRequest(password)).onOk { forget() }
    override suspend fun sessions(): Outcome<List<SessionDto>> = api.get("me/sessions")
    override suspend fun removeSession(id: String): Outcome<Unit> = api.delete("me/sessions/$id")
    override suspend fun signOut() { withTimeoutOrNull(3_000) { api.send("me/sign-out") }; forget() }
    override suspend fun signOutEverywhere(): Outcome<Unit> = api.send("me/sign-out-all").onOk { forget() }

    private suspend fun forgetData() { newPin = null; vault.clear(); tokenStore.tokens = null; biometrics.clear(); feeds.clear(); reminders.plan(emptyList()) }
    private suspend fun forget() = withContext(work + NonCancellable) { current.value = SessionState.SignedOut; forgetData() }
}
