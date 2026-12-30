package com.kanz.server

import com.kanz.core.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.*
import java.security.spec.*
import java.time.Duration
import java.util.Base64
import javax.imageio.ImageIO
import org.bouncycastle.crypto.ec.CustomNamedCurves
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.*

/**
 * The digital signature on profile pictures: ECDSA with P-256 and SHA-256. Only the server has the private key.
 * It covers the owner as well as the picture, so a picture cannot be changed or moved to somebody else.
 */
class PhotoSigner(secret: String) {
    private val curve = CustomNamedCurves.getByName("secp256r1")
    private val d = BigInteger(1, KeyedHash(secret).bytes("photo-signature")).mod(curve.n - BigInteger.ONE) + BigInteger.ONE
    private val key: PrivateKey = KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(d, AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)))
    /** The public point: 04, x, y. */
    val publicKey: String = Base64.getEncoder().encodeToString(curve.g.multiply(d).normalize().getEncoded(false))
    fun sign(userId: String, image: ByteArray): String = Base64.getEncoder().encodeToString(Signature.getInstance("SHA256withECDSA").apply { initSign(key); update(PhotoRules.signed(userId, image)) }.sign())
}

/** Only the owner can read, change or remove a picture. */
class PhotoService(private val db: Db, private val auth: AuthService, private val signer: PhotoSigner, private val limiter: RateLimiter) {
    val publicKey get() = signer.publicKey

    suspend fun get(caller: Caller): PhotoDto = db.tx {
        Photos.selectAll().where { Photos.userId eq caller.userId }.singleOrNull()?.let { PhotoDto(it[Photos.version], Base64.getEncoder().encodeToString(it[Photos.image]), it[Photos.signature]) }
    } ?: refuse(ErrorCode.NOT_FOUND)

    suspend fun save(caller: Caller, request: SavePhotoRequest): UserDto {
        limiter.check("photo", caller.userId, 20, Duration.ofHours(1))
        val sent = try { Base64.getDecoder().decode(request.image) } catch (e: IllegalArgumentException) { ByteArray(0) }
        val clean = redraw(sent); checkField(clean != null && clean.size < PhotoRules.MAX_BYTES, "image")
        val version = MessageDigest.getInstance("SHA-256").digest(clean!!).take(8).joinToString("") { "%02x".format(it) }
        return db.tx {
            Photos.upsert { it[userId] = caller.userId; it[Photos.version] = version; it[image] = clean; it[signature] = signer.sign(caller.userId, clean); it[updatedAt] = java.time.OffsetDateTime.now() }
            auth.user(caller.userId, caller.sessionId)
        }
    }
    suspend fun remove(caller: Caller): UserDto = db.tx { Photos.deleteWhere { userId eq caller.userId }; auth.user(caller.userId, caller.sessionId) }

    /** Decodes and writes the picture again: this drops location and other hidden data, and anything that is not really a picture. */
    private fun redraw(sent: ByteArray): ByteArray? {
        if (sent.isEmpty() || sent.size >= PhotoRules.MAX_BYTES) return null
        return try {
            ImageIO.createImageInputStream(ByteArrayInputStream(sent)).use { input ->
                val reader = ImageIO.getImageReadersByFormatName("jpeg").next()
                try {
                    reader.setInput(input, true, true)
                    // The size is checked before decoding, so a tiny file cannot unpack into a huge picture.
                    if (reader.getWidth(0) !in 1..PhotoRules.MAX_SIDE || reader.getHeight(0) !in 1..PhotoRules.MAX_SIDE) return null
                    val picture = reader.read(0)
                    ByteArrayOutputStream().takeIf { ImageIO.write(picture, "jpeg", it) }?.toByteArray()
                } finally { reader.dispose() }
            }
        } catch (e: java.io.IOException) { null } catch (e: RuntimeException) { null }
    }
    private companion object { init { ImageIO.setUseCache(false) } }
}
