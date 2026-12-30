package com.kanz.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.kanz.core.PhotoRules
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val ecdsaCheck = SignatureCheck { key, message, signature ->
    runCatching {
        require(key.size == 65 && key[0] == 4.toByte())
        val curve = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)
        val point = ECPoint(BigInteger(1, key.copyOfRange(1, 33)), BigInteger(1, key.copyOfRange(33, 65)))
        Signature.getInstance("SHA256withECDSA").apply { initVerify(KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, curve))); update(message) }.verify(signature)
    }.getOrDefault(false)
}

@Composable
actual fun rememberPhotoPicker(onPhoto: (ByteArray?) -> Unit): () -> Unit {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val done by rememberUpdatedState(onPhoto)
    val launcher = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) scope.launch { done(withContext(Dispatchers.IO) { runCatching { square(context, uri) }.getOrNull() }) } }
    return { launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
}

private fun square(context: Context, uri: Uri): ByteArray {
    fun <T> open(read: (java.io.InputStream) -> T): T = context.contentResolver.openInputStream(uri)!!.use(read)
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }; open { BitmapFactory.decodeStream(it, null, size) }
    val side = PhotoRules.SIDE; var sample = 1
    // Big photos are read smaller, so they never fill the memory.
    while (minOf(size.outWidth, size.outHeight) / (sample * 2) >= side) sample *= 2
    val picture = open { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }) }!!
    val turn = Matrix().apply { when (open { ExifInterface(it) }.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f); ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f); ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f); ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }; ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
    } }
    val part = minOf(picture.width, picture.height); turn.postScale(side.toFloat() / part, side.toFloat() / part)
    val cut = Bitmap.createBitmap(picture, (picture.width - part) / 2, (picture.height - part) / 2, part, part, turn, true)
    // See-through parts would turn black in a JPEG.
    val flat = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); android.graphics.Canvas(flat).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(cut, null, android.graphics.Rect(0, 0, side, side), null) }
    return ByteArrayOutputStream().also { flat.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
}
