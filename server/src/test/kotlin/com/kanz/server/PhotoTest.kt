package com.kanz.server

import com.kanz.core.*
import io.ktor.client.request.get
import io.ktor.http.*
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.*
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.test.*

class PhotoTest {
    private fun picture(side: Int, format: String = "jpeg", noise: Boolean = false): ByteArray {
        val random = java.util.Random(1); val image = BufferedImage(side, side, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until side) for (y in 0 until side) image.setRGB(x, y, if (noise) random.nextInt(0xFFFFFF) else x * 255 / side shl 16 or (y * 255 / side))
        return ByteArrayOutputStream().also { ImageIO.write(image, format, it) }.toByteArray()
    }
    private fun ByteArray.b64() = Base64.getEncoder().encodeToString(this)
    private fun String.unb64() = Base64.getDecoder().decode(this)
    /** Checks a signature the way the phone does, with only the public key. */
    private fun genuine(key: String, userId: String, photo: PhotoDto): Boolean {
        val point = key.unb64(); val params = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)
        val public = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(BigInteger(1, point.copyOfRange(1, 33)), BigInteger(1, point.copyOfRange(33, 65))), params))
        return Signature.getInstance("SHA256withECDSA").apply { initVerify(public); update(PhotoRules.signed(userId, photo.image.unb64())) }.verify(photo.signature.unb64())
    }

    @Test fun aSavedPictureIsSignedForItsOwner() = kanzTest {
        val a = person(); val b = person()
        assertNull(a.user.photo); a.get("/me/photo").refused(ErrorCode.NOT_FOUND)
        // Hidden data after the start of the file, like a camera adds.
        val plain = picture(512); val secret = "GPS 24.7136 46.6753".toByteArray()
        val withComment = plain.copyOfRange(0, 2) + byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, (secret.size + 2).toByte()) + secret + plain.copyOfRange(2, plain.size)
        val saved = a.call(HttpMethod.Put, "/me/photo", SavePhotoRequest(withComment.b64())).ok<UserDto>()
        val photo = a.get("/me/photo").ok<PhotoDto>(); assertEquals(saved.photo, photo.version); assertFalse("GPS" in photo.image.unb64().decodeToString())
        val key = http.get("/v1/auth/config").ok<AuthConfig>().photoKey!!
        assertTrue(genuine(key, a.user.id, photo))
        assertFalse(genuine(key, b.user.id, photo), "The signature belongs to one person")
        assertFalse(genuine(key, a.user.id, photo.copy(image = photo.image.unb64().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }.b64())))
        b.get("/me/photo").refused(ErrorCode.NOT_FOUND); b.call(HttpMethod.Delete, "/me/photo").ok<UserDto>()
        assertEquals(photo, a.get("/me/photo").ok()); assertNull(a.call(HttpMethod.Delete, "/me/photo").ok<UserDto>().photo)
    }

    @Test fun onlySmallJpegsAreAccepted() = kanzTest {
        val a = person(); suspend fun send(bytes: ByteArray) = a.call(HttpMethod.Put, "/me/photo", SavePhotoRequest(bytes.b64()))
        send("<script>".toByteArray()).refused(ErrorCode.VALIDATION); send(picture(64, "png")).refused(ErrorCode.VALIDATION); send(picture(1025)).refused(ErrorCode.VALIDATION)
        send(picture(512).copyOf(300)).refused(ErrorCode.VALIDATION); send(picture(64) + ByteArray(1_000_000)).refused(ErrorCode.VALIDATION)
        assertEquals(HttpStatusCode.PayloadTooLarge, send(ByteArray(1_200_000)).status)
        send(picture(1024, noise = true)).let { r -> if (r.status == HttpStatusCode.OK) assertTrue(a.get("/me/photo").ok<PhotoDto>().image.unb64().size < 1_000_000) }
    }
}
