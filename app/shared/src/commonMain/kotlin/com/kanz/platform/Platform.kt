package com.kanz.platform

import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.kanz.domain.BiometricKind
import org.koin.core.module.Module

/** Secrets and encryption, held by Android Keystore or the iOS Keychain. */
interface Vault {
    fun get(name: String): String?
    fun put(name: String, value: String)
    fun remove(name: String)
    fun clear()
    fun seal(plain: ByteArray): ByteArray
    /** Null when the data was damaged or made with another key. */
    fun open(sealed: ByteArray): ByteArray?
}

/** A secret that only comes out after the fingerprint or face was recognised. */
interface BiometricLock {
    val kind: BiometricKind
    suspend fun store(secret: String, prompt: String): Boolean
    suspend fun read(prompt: String): Result
    fun clear()
    sealed interface Result { data class Secret(val value: String) : Result; data object Cancelled : Result; data object Unusable : Result }
}

interface Phone {
    val name: String
    val platform: String
    fun hasNetwork(): Boolean
    /** True when the request certainly never reached the server. */
    fun neverSent(error: Throwable): Boolean
}

/** Things handed to other apps. */
interface Sharing {
    fun text(text: String)
    fun file(name: String, mime: String, bytes: ByteArray)
    fun email(address: String, subject: String)
    fun appSettings()
}

data class PhoneReminder(val id: String, val title: String, val text: String, val atEpochMillis: Long)
interface PhoneReminders {
    suspend fun allowed(): Boolean
    suspend fun ask(): Boolean
    /** Replaces everything that was planned before. */
    fun plan(reminders: List<PhoneReminder>)
}

fun interface PinHasher { fun hash(pin: String, salt: ByteArray): ByteArray }

expect fun platformModule(): Module
expect val isDebugBuild: Boolean
expect val defaultServerUrl: String
expect val systemLanguage: String
/** Android can block screenshots; iOS cannot. */
expect val canBlockScreenshots: Boolean
/** Where the system cannot hide the preview in the app switcher by itself. */
expect val coverWhenInactive: Boolean
expect fun secureRandom(size: Int): ByteArray

/** Makes texts, plurals and dates follow the language chosen in the app. */
@Composable expect fun ProvideLanguage(code: String, content: @Composable () -> Unit)
expect fun setProcessLanguage(code: String)
@Composable expect fun rememberReduceMotion(): Boolean
/** While shown: no screenshots and an empty preview in the app switcher. */
@Composable expect fun SecureScreen(on: Boolean)
/** Full brightness while a code is shown to somebody else's camera. */
@Composable expect fun BrightScreen()
/** Light icons on the red and green headers. */
expect fun setStatusBarIcons(light: Boolean)
/** Set when a screen appears and again when it is really in front. Not on every recomposition: the screen that is leaving still recomposes. */
@Composable fun StatusBarIcons(light: Boolean) { DisposableEffect(light) { setStatusBarIcons(light); onDispose { } }; LifecycleResumeEffect(light) { setStatusBarIcons(light); onPauseOrDispose { } } }

enum class CameraAccess { Unknown, Allowed, Refused, NoCamera }
class CameraPermission(val access: CameraAccess, val ask: () -> Unit)
@Composable expect fun rememberCameraPermission(): CameraPermission
@Composable expect fun QrCamera(torch: Boolean, onCode: (String) -> Unit, modifier: Modifier)
expect fun androidx.compose.ui.graphics.ImageBitmap.toPng(): ByteArray

/** Checks an ECDSA signature (P-256, SHA-256) with the system's own cryptography. [publicKey] is the plain point: 04, x, y. */
fun interface SignatureCheck { fun genuine(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean }
/** Opens the system's picture chooser, which needs no permission. Gives a square JPEG of 512 pixels, or null when the file cannot be read. Nothing happens after a cancel. */
@Composable expect fun rememberPhotoPicker(onPhoto: (ByteArray?) -> Unit): () -> Unit
