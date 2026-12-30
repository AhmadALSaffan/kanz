@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.kanz.platform

import androidx.compose.runtime.*
import com.kanz.core.PhotoRules
import kotlinx.cinterop.*
import platform.CoreFoundation.*
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.*
import platform.PhotosUI.*
import platform.Security.*
import platform.UIKit.*
import platform.darwin.*

val ecdsaCheck = SignatureCheck { key, message, signature ->
    val about = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
    CFDictionaryAddValue(about, kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom); CFDictionaryAddValue(about, kSecAttrKeyClass, kSecAttrKeyClassPublic)
    val held = listOf(key, message, signature).map { CFBridgingRetain(it.toData()) }
    @Suppress("UNCHECKED_CAST") val data = held.map { it as CFDataRef? }
    val public = SecKeyCreateWithData(data[0], about, null)
    val genuine = public != null && SecKeyVerifySignature(public, kSecKeyAlgorithmECDSASignatureMessageX962SHA256, data[1], data[2], null)
    if (public != null) CFRelease(public); held.forEach { CFRelease(it) }; CFRelease(about)
    genuine
}

private class PhotoChooser(val done: (ByteArray?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, null)
        val item = (didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider ?: return
        item.loadDataRepresentationForTypeIdentifier("public.image") { data, _ ->
            val jpeg = data?.let { UIImage.imageWithData(it) }?.let(::square)
            dispatch_async(dispatch_get_main_queue()) { done(jpeg) }
        }
    }
}
/** Drawing also turns the picture the right way up and leaves hidden data behind. */
private fun square(image: UIImage): ByteArray? {
    val side = PhotoRules.SIDE.toDouble(); val (w, h) = image.size.useContents { width to height }
    if (w <= 0 || h <= 0) return null
    val scale = side / minOf(w, h); val format = UIGraphicsImageRendererFormat.defaultFormat().apply { setScale(1.0); setOpaque(true) }
    val drawn = UIGraphicsImageRenderer(CGSizeMake(side, side), format).imageWithActions { UIColor.whiteColor.setFill(); UIRectFill(CGRectMake(0.0, 0.0, side, side)); image.drawInRect(CGRectMake((side - w * scale) / 2, (side - h * scale) / 2, w * scale, h * scale)) }
    return UIImageJPEGRepresentation(drawn, 0.88)?.toBytes()
}

@Composable
actual fun rememberPhotoPicker(onPhoto: (ByteArray?) -> Unit): () -> Unit {
    val done by rememberUpdatedState(onPhoto)
    // Kept here, because the system holds its delegate only weakly.
    val chooser = remember { PhotoChooser { done(it) } }
    return {
        val picker = PHPickerViewController(PHPickerConfiguration().apply { setFilter(PHPickerFilter.imagesFilter); setSelectionLimit(1) })
        picker.delegate = chooser; topController()?.presentViewController(picker, true, null)
    }
}
