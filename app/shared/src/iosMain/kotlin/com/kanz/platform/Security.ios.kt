@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.kanz.platform

import com.kanz.domain.BiometricKind
import kotlin.coroutines.resume
import kotlin.io.encoding.Base64
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreCrypto.*
import platform.CoreFoundation.*
import platform.Foundation.*
import platform.LocalAuthentication.*
import platform.Security.*
import platform.posix.memcpy

actual fun secureRandom(size: Int): ByteArray = ByteArray(size).also { bytes ->
    if (size > 0) bytes.usePinned { check(SecRandomCopyBytes(kSecRandomDefault, size.convert(), it.addressOf(0)) == errSecSuccess) }
}
internal fun ByteArray.toData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }
internal fun NSData.toBytes(): ByteArray = ByteArray(length.toInt()).also { out -> if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) } }

/** Small wrapper over the Keychain. Items stay on this phone and are readable only after it is unlocked. */
private class Keychain(private val service: String) {
    private fun query(name: String?, build: CFMutableDictionaryRef?.() -> Unit = {}): CFMutableDictionaryRef? {
        val q = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionaryAddValue(q, kSecClass, kSecClassGenericPassword)
        add(q, kSecAttrService, service); name?.let { add(q, kSecAttrAccount, it) }
        q.build()
        return q
    }
    private fun add(q: CFMutableDictionaryRef?, key: CFStringRef?, value: Any) { val v = CFBridgingRetain(value); CFDictionaryAddValue(q, key, v); CFRelease(v) }

    fun put(name: String, value: ByteArray, access: SecAccessControlRef? = null): Boolean {
        remove(name)
        val q = query(name) {
            add(this, kSecValueData, value.toData())
            if (access != null) CFDictionaryAddValue(this, kSecAttrAccessControl, access) else CFDictionaryAddValue(this, kSecAttrAccessible, kSecAttrAccessibleWhenUnlockedThisDeviceOnly)
        }
        return (SecItemAdd(q, null) == errSecSuccess).also { CFRelease(q) }
    }
    /** The status tells a cancelled prompt from a missing item. */
    fun get(name: String, context: LAContext? = null): Pair<Int, ByteArray?> = memScoped {
        val q = query(name) { CFDictionaryAddValue(this, kSecReturnData, kCFBooleanTrue); CFDictionaryAddValue(this, kSecMatchLimit, kSecMatchLimitOne); context?.let { add(this, kSecUseAuthenticationContext, it) } }
        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(q, result.ptr); CFRelease(q)
        status to if (status == errSecSuccess) (CFBridgingRelease(result.value) as? NSData)?.toBytes() else null
    }
    fun remove(name: String?) { val q = query(name); SecItemDelete(q); CFRelease(q) }
}

/** Secrets sit in the Keychain. Cached data is sealed with AES-256 and checked with HMAC-SHA256. */
class KeychainVault : Vault {
    private val items = Keychain("com.kanz.vault"); private val keys = Keychain("com.kanz.keys")
    init {
        // Keychain items survive deleting the app. A new install must start signed out.
        val defaults = NSUserDefaults.standardUserDefaults
        if (!defaults.boolForKey("kanz.installed")) { items.remove(null); keys.remove(null); Keychain("com.kanz.biometric").remove(null); defaults.setBool(true, "kanz.installed") }
    }
    private val key: ByteArray by lazy { keys.get("data").second?.takeIf { it.size == 64 } ?: secureRandom(64).also { keys.put("data", it) } }

    override fun get(name: String) = items.get(name).second?.decodeToString()
    override fun put(name: String, value: String) { items.put(name, value.encodeToByteArray()) }
    override fun remove(name: String) = items.remove(name)
    override fun clear() = items.remove(null)
    override fun seal(plain: ByteArray): ByteArray { val iv = secureRandom(16); val body = iv + aes(kCCEncrypt, plain, iv); return body + mac(body) }
    override fun open(sealed: ByteArray): ByteArray? {
        if (sealed.size < 16 + 16 + 32) return null
        val body = sealed.copyOf(sealed.size - 32); val expected = mac(body)
        var difference = 0
        for (i in 0 until 32) difference = difference or (expected[i].toInt() xor sealed[body.size + i].toInt())
        return if (difference != 0) null else runCatching { aes(kCCDecrypt, body.copyOfRange(16, body.size), body.copyOf(16)) }.getOrNull()
    }
    private fun aes(operation: UInt, input: ByteArray, iv: ByteArray): ByteArray = memScoped {
        val out = ByteArray(input.size + 16); val moved = alloc<platform.posix.size_tVar>()
        val status = key.copyOf(32).usePinned { k -> iv.usePinned { v -> out.usePinned { o ->
            val pinned = if (input.isEmpty()) null else input.pin()
            try { CCCrypt(operation, kCCAlgorithmAES, kCCOptionPKCS7Padding, k.addressOf(0), 32.convert(), v.addressOf(0), pinned?.addressOf(0), input.size.convert(), o.addressOf(0), out.size.convert(), moved.ptr) } finally { pinned?.unpin() }
        } } }
        check(status == kCCSuccess)
        out.copyOf(moved.value.toInt())
    }
    private fun mac(data: ByteArray): ByteArray = ByteArray(32).also { out ->
        key.copyOfRange(32, 64).usePinned { k -> data.usePinned { d -> out.usePinned { o -> CCHmac(kCCHmacAlgSHA256, k.addressOf(0), 32.convert(), d.addressOf(0), data.size.convert(), o.addressOf(0)) } } }
    }
}

/** The secret is a Keychain item that needs the current set of faces or fingers. Adding a new one makes it unreadable. */
class KeychainBiometricLock : BiometricLock {
    private val items = Keychain("com.kanz.biometric")
    override val kind: BiometricKind get() {
        val context = LAContext()
        if (!context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, null)) return BiometricKind.None
        return if (context.biometryType == LABiometryTypeFaceID) BiometricKind.Face else BiometricKind.Fingerprint
    }
    override suspend fun store(secret: String, prompt: String): Boolean {
        if (!confirm(LAContext(), prompt)) return false
        val access = SecAccessControlCreateWithFlags(null, kSecAttrAccessibleWhenUnlockedThisDeviceOnly, kSecAccessControlBiometryCurrentSet, null) ?: return false
        return withContext(Dispatchers.IO) { items.put("secret", secret.encodeToByteArray(), access) }.also { CFRelease(access) }
    }
    override suspend fun read(prompt: String): BiometricLock.Result = withContext(Dispatchers.IO) {
        val context = LAContext().apply { localizedReason = prompt.substringBefore('\n'); localizedFallbackTitle = "" }
        val (status, bytes) = items.get("secret", context)
        when {
            bytes != null -> BiometricLock.Result.Secret(bytes.decodeToString())
            status == errSecItemNotFound -> BiometricLock.Result.Unusable
            else -> BiometricLock.Result.Cancelled
        }
    }
    override fun clear() = items.remove(null)
    private suspend fun confirm(context: LAContext, prompt: String): Boolean = suspendCancellableCoroutine { next ->
        context.localizedFallbackTitle = ""
        context.evaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, prompt.substringBefore('\n')) { ok, _ -> if (next.isActive) next.resume(ok) }
    }
}

val pbkdf2 = PinHasher { pin, salt ->
    ByteArray(32).also { out ->
        salt.asUByteArray().usePinned { s -> out.asUByteArray().usePinned { o -> check(CCKeyDerivationPBKDF(kCCPBKDF2, pin, pin.length.convert(), s.addressOf(0), salt.size.convert(), kCCPRFHmacAlgSHA256, 120_000u, o.addressOf(0), 32.convert()) == kCCSuccess) } }
    }
}
