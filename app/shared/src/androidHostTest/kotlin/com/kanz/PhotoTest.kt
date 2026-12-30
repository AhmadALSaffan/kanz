package com.kanz

import com.kanz.core.*
import com.kanz.data.ProfilePhotos
import com.kanz.platform.ecdsaCheck
import io.ktor.http.HttpStatusCode
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import kotlin.io.encoding.Base64
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*

class PhotoTest {
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private fun java.math.BigInteger.fixed() = toByteArray().let { b -> ByteArray(32).also { out -> val used = b.takeLast(32); used.forEachIndexed { i, v -> out[32 - used.size + i] = v } } }
    private val public = (keys.public as ECPublicKey).w.let { byteArrayOf(4) + it.affineX.fixed() + it.affineY.fixed() }
    private val picture = ByteArray(500) { it.toByte() }
    private fun signed(owner: String) = PhotoDto("v1", Base64.encode(picture), Base64.encode(Signature.getInstance("SHA256withECDSA").apply { initSign(keys.private); update(PhotoRules.signed(owner, picture)) }.sign()))

    private suspend fun TestScope.shown(photo: PhotoDto): ByteArray? {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val app = TestApp(backgroundScope, dispatcher) { r -> when (r.path) {
            "auth/login" -> answer(SignedIn(tokens, user.copy(photo = "v1"))); "auth/config" -> answer(AuthConfig(true, true, Base64.encode(public))); "me/photo" -> answer(photo)
            else -> refuse(ErrorCode.NOT_FOUND, HttpStatusCode.NotFound)
        } }
        val photos = ProfilePhotos(app.api, app.feeds, app.session, app.vault, ecdsaCheck, backgroundScope, dispatcher)
        app.session.signIn("test@kanz.test", "a long password")
        var last: ByteArray? = null
        backgroundScope.launch(dispatcher) { photos.photo.collect { last = it } }
        // The key is asked for only once a picture has arrived; after it, the check itself needs a moment.
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (app.vault.get("photoKey") == null) delay(10) }; delay(200) }
        return last
    }
    @Test fun aGenuinePictureIsShown() = runTest { assertContentEquals(picture, shown(signed("u1"))) }
    @Test fun aChangedPictureIsNot() = runTest { assertNull(shown(signed("u1").copy(image = Base64.encode(picture.copyOf().also { it[9] = 0 })))) }
    @Test fun somebodyElsesPictureIsNot() = runTest { assertNull(shown(signed("u2"))) }
}
