package com.kanz.platform

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors

@Composable
actual fun rememberCameraPermission(): CameraPermission {
    val context = LocalContext.current
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var access by remember { mutableStateOf(when { !context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) -> CameraAccess.NoCamera; granted() -> CameraAccess.Allowed; else -> CameraAccess.Unknown }) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { access = if (it) CameraAccess.Allowed else CameraAccess.Refused }
    // The person may come back from system settings.
    LifecycleResumeEffect(Unit) { if (access != CameraAccess.NoCamera && granted()) access = CameraAccess.Allowed; onPauseOrDispose { } }
    return CameraPermission(access) { launcher.launch(Manifest.permission.CAMERA) }
}

/** Reads codes on the phone. No picture is saved or sent. */
@Composable
actual fun QrCamera(torch: Boolean, onCode: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val found by rememberUpdatedState(onCode)
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    DisposableEffect(owner) {
        val executor = Executors.newSingleThreadExecutor(); val reader = QRCodeReader(); val main = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null; var gone = false
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (gone) return@addListener
            runCatching {
                provider = future.get()
                val preview = Preview.Builder().build().apply { surfaceProvider = view.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(android.util.Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build()
                analysis.setAnalyzer(executor) { image -> image.use { read(it, reader) }?.let { text -> main.execute { if (!gone) found(text) } } }
                val lens = if (provider!!.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                camera = provider!!.bindToLifecycle(owner, lens, preview, analysis)
            }
        }, main)
        onDispose { gone = true; provider?.unbindAll(); executor.shutdown() }
    }
    LaunchedEffect(torch, camera) { camera?.takeIf { it.cameraInfo.hasFlashUnit() }?.cameraControl?.enableTorch(torch) }
    AndroidView({ view }, modifier)
}

private fun read(image: ImageProxy, reader: QRCodeReader): String? {
    val plane = image.planes[0]; val buffer = plane.buffer
    val bytes = ByteArray(buffer.remaining()).also(buffer::get)
    if (bytes.size < plane.rowStride * (image.height - 1) + image.width) return null
    val source = PlanarYUVLuminanceSource(bytes, plane.rowStride, image.height, 0, 0, image.width, image.height, false)
    return try { reader.decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text } catch (e: ReaderException) { null } finally { reader.reset() }
}
