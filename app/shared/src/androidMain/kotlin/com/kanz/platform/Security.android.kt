package com.kanz.platform

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import com.kanz.domain.BiometricKind
import java.lang.ref.WeakReference
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private const val AES = "AES/GCM/NoPadding"
private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
private fun newKey(alias: String, build: KeyGenParameterSpec.Builder.() -> Unit = {}): SecretKey =
    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).apply(build).build())
    }.generateKey()

/** Values are encrypted with a key that never leaves Android Keystore. */
class KeystoreVault(context: Context) : Vault {
    private val file = context.getSharedPreferences("vault", Context.MODE_PRIVATE)
    private val key: SecretKey by lazy { synchronized(LOCK) { (keyStore().getKey(ALIAS, null) as? SecretKey) ?: newKey(ALIAS) } }

    override fun get(name: String) = file.getString(name, null)?.let { open(Base64.decode(it, Base64.NO_WRAP)) }?.decodeToString()
    override fun put(name: String, value: String) = file.edit(commit = true) { putString(name, Base64.encodeToString(seal(value.encodeToByteArray()), Base64.NO_WRAP)) }
    override fun remove(name: String) = file.edit(commit = true) { remove(name) }
    override fun clear() = file.edit(commit = true) { clear() }
    override fun seal(plain: ByteArray): ByteArray { val c = Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, key) }; return c.iv + c.doFinal(plain) }
    override fun open(sealed: ByteArray): ByteArray? = runCatching {
        Cipher.getInstance(AES).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12)) }.doFinal(sealed, 12, sealed.size - 12)
    }.getOrNull()
    private companion object { const val ALIAS = "kanz.vault"; val LOCK = Any() }
}

/** The screen that is showing, for system dialogs that need one. */
object CurrentActivity { private var ref = WeakReference<FragmentActivity>(null); fun set(a: FragmentActivity) { ref = WeakReference(a) }; val value get() = ref.get() }

/** The secret is encrypted with a key that Keystore only releases for one use after a strong biometric. */
class KeystoreBiometricLock(private val context: Context) : BiometricLock {
    private val file = context.getSharedPreferences("biometric", Context.MODE_PRIVATE)
    override val kind get() = if (BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS) BiometricKind.Fingerprint else BiometricKind.None

    override suspend fun store(secret: String, prompt: String): Boolean {
        val cipher = runCatching {
            clear()
            Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, newKey(ALIAS) { setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true) }) }
        }.getOrNull() ?: return false
        val open = ask(cipher, prompt) ?: return false
        val sealed = open.iv + open.doFinal(secret.encodeToByteArray())
        file.edit(commit = true) { putString("secret", Base64.encodeToString(sealed, Base64.NO_WRAP)) }
        return true
    }
    override suspend fun read(prompt: String): BiometricLock.Result {
        val sealed = file.getString("secret", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return BiometricLock.Result.Unusable
        val cipher = try {
            val key = keyStore().getKey(ALIAS, null) ?: return BiometricLock.Result.Unusable
            Cipher.getInstance(AES).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12)) }
        } catch (e: KeyPermanentlyInvalidatedException) { return BiometricLock.Result.Unusable } catch (e: java.security.GeneralSecurityException) { return BiometricLock.Result.Unusable }
        val open = ask(cipher, prompt) ?: return BiometricLock.Result.Cancelled
        return runCatching { BiometricLock.Result.Secret(open.doFinal(sealed, 12, sealed.size - 12).decodeToString()) }.getOrDefault(BiometricLock.Result.Unusable)
    }
    override fun clear() { file.edit(commit = true) { clear() }; runCatching { keyStore().deleteEntry(ALIAS) } }

    private suspend fun ask(cipher: Cipher, prompt: String): Cipher? = withContext(Dispatchers.Main) {
        val activity = CurrentActivity.value ?: return@withContext null
        suspendCancellableCoroutine { next ->
            val dialog = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if (next.isActive) next.resume(result.cryptoObject?.cipher) }
                override fun onAuthenticationError(code: Int, message: CharSequence) { if (next.isActive) next.resume(null) }
            })
            val lines = prompt.split('\n')
            dialog.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(lines[0]).setNegativeButtonText(lines.getOrElse(1) { "PIN" }).setAllowedAuthenticators(BIOMETRIC_STRONG).build(), BiometricPrompt.CryptoObject(cipher))
            next.invokeOnCancellation { activity.runOnUiThread { dialog.cancelAuthentication() } }
        }
    }
    private companion object { const val ALIAS = "kanz.biometric" }
}

val pbkdf2 = PinHasher { pin, salt -> SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded }
actual fun secureRandom(size: Int) = ByteArray(size).also(SecureRandom()::nextBytes)
