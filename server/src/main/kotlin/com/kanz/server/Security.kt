package com.kanz.server

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

private val random = SecureRandom()

object Ids {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ" // no I, L, O, U: easy to read aloud
    fun new(): String = java.util.UUID.randomUUID().toString()
    fun kanzId() = "KZ" + pick(8)
    fun reference() = "KNZ-" + pick(4) + "-" + pick(6)
    fun digits(count: Int) = buildString { repeat(count) { append(random.nextInt(10)) } }
    fun token(): String = ByteArray(32).also(random::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
    private fun pick(n: Int) = buildString { repeat(n) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
}

/** Argon2id for passwords and PINs. Format: iterations$memoryKb$salt$hash. */
object Hasher {
    private const val ITERATIONS = 2
    private const val MEMORY_KB = 19_456 // OWASP minimum for Argon2id with 2 iterations
    /** Checked when an account does not exist, so the answer takes the same time. */
    val decoy: String by lazy { hash(Ids.token()) }

    fun hash(secret: String): String {
        val salt = ByteArray(16).also(random::nextBytes)
        return listOf(ITERATIONS, MEMORY_KB, salt.b64(), derive(secret, salt, ITERATIONS, MEMORY_KB).b64()).joinToString("$")
    }
    fun verify(secret: String, stored: String): Boolean {
        val (iterations, memory, salt, hash) = stored.split("$")
        return MessageDigest.isEqual(derive(secret, salt.unb64(), iterations.toInt(), memory.toInt()), hash.unb64())
    }
    private fun derive(secret: String, salt: ByteArray, iterations: Int, memory: Int): ByteArray {
        val generator = Argon2BytesGenerator()
        generator.init(Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withSalt(salt).withIterations(iterations).withMemoryAsKB(memory).withParallelism(1).build())
        return ByteArray(32).also { generator.generateBytes(secret.toByteArray(), it) }
    }
    private fun ByteArray.b64() = Base64.getEncoder().encodeToString(this)
    private fun String.unb64() = Base64.getDecoder().decode(this)
}

/** Keyed hash for values that are already random (tokens) or short-lived (email codes). */
class KeyedHash(secret: String) {
    private val key = SecretKeySpec(secret.toByteArray(), "HmacSHA256")
    fun of(value: String): String = bytes(value).joinToString("") { "%02x".format(it) }
    fun bytes(value: String): ByteArray = Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(value.toByteArray())
    fun matches(value: String, hash: String) = MessageDigest.isEqual(of(value).toByteArray(), hash.toByteArray())
}

object CommonPasswords {
    private val list: Set<String> by lazy {
        CommonPasswords::class.java.getResource("/common-passwords.txt")!!.readText().lineSequence().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    }
    fun contains(password: String): Boolean {
        val p = password.lowercase()
        return p in list || p.trimEnd { !it.isLetter() } in list || p.toSet().size < 4
    }
}
