package com.kanz.domain

import com.kanz.core.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    /** Signed in, but this phone has no PIN yet. */
    data class NeedsPin(val user: UserDto) : SessionState
    data class Locked(val user: UserDto) : SessionState
    /** [fresh] right after the PIN was made: the "account ready" screen comes first. */
    data class Open(val user: UserDto, val fresh: Boolean = false) : SessionState
}
val SessionState.userOrNull: UserDto? get() = when (this) { is SessionState.NeedsPin -> user; is SessionState.Locked -> user; is SessionState.Open -> user; else -> null }

/** Result of checking the PIN on the phone. The server checks it again for every payment. */
sealed interface PinCheck {
    data object Right : PinCheck
    data class Wrong(val left: Int) : PinCheck
    data class Wait(val seconds: Long) : PinCheck
}

enum class BiometricKind { None, Fingerprint, Face }

interface SessionRepository {
    val state: StateFlow<SessionState>
    val biometricKind: BiometricKind
    suspend fun start()
    suspend fun config(): Outcome<AuthConfig>
    suspend fun signUp(name: String, email: String, password: String): Outcome<CodeSent>
    suspend fun resendCode(email: String): Outcome<CodeSent>
    suspend fun verifyEmail(email: String, code: String, password: String): Outcome<Unit>
    suspend fun signIn(email: String, password: String): Outcome<Unit>
    suspend fun tryDemo(): Outcome<Unit>
    suspend fun forgotPassword(email: String): Outcome<CodeSent>
    suspend fun resetPassword(email: String, code: String, password: String): Outcome<Unit>

    suspend fun createPin(pin: String): Outcome<Unit>
    suspend fun changePin(old: String, new: String): Outcome<Unit>
    suspend fun checkPin(pin: String): PinCheck
    suspend fun waitSeconds(): Long
    fun unlock()
    fun lock()
    fun finishWelcome()

    /** Asks the server for a secret and locks it behind the fingerprint or face. Without [approval] it uses the PIN that was made a moment ago. */
    suspend fun enableBiometrics(approval: Approval?, prompt: String): Outcome<Boolean>
    suspend fun disableBiometrics(): Outcome<Unit>
    /** Null when the person cancelled or biometrics are not usable any more. */
    suspend fun biometricApproval(prompt: String): Approval?

    suspend fun refreshUser(): Problem?
    suspend fun updateUser(change: UpdateUserRequest): Outcome<Unit>
    suspend fun changePassword(old: String, new: String): Outcome<Unit>
    suspend fun deleteAccount(password: String): Outcome<Unit>
    suspend fun sessions(): Outcome<List<SessionDto>>
    suspend fun removeSession(id: String): Outcome<Unit>
    suspend fun signOut()
    suspend fun signOutEverywhere(): Outcome<Unit>
}

/** Choices saved on this phone. */
data class AppSettings(val language: String, val hideAmounts: Boolean = false, val hideOnOpen: Boolean = false, val blockScreenshots: Boolean = true, val reminders: Boolean = false)
interface SettingsRepository {
    val settings: StateFlow<AppSettings>
    suspend fun load()
    suspend fun change(edit: (AppSettings) -> AppSettings)
}

/** The profile picture of the signed-in person. */
interface PhotoRepository {
    /** A picture whose signature was checked, or null. */
    val photo: Flow<ByteArray?>
    suspend fun save(jpeg: ByteArray): Outcome<Unit>
    suspend fun remove(): Outcome<Unit>
}
