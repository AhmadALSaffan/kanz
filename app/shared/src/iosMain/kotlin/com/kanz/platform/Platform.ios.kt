@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package com.kanz.platform

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.viewinterop.UIKitView
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.room.Room
import androidx.room.RoomDatabase
import com.kanz.data.SnapshotDatabase
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import kotlin.coroutines.resume
import kotlinx.cinterop.*
import kotlinx.coroutines.suspendCancellableCoroutine
import okio.Path.Companion.toPath
import org.koin.dsl.module
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.AVFoundation.*
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGRectZero
import platform.Foundation.*
import platform.Network.*
import platform.UIKit.*
import platform.UserNotifications.*
import platform.darwin.*

actual val isDebugBuild get() = Platform.isDebugBinary
actual val defaultServerUrl = "http://localhost:8080" // the Mac, seen from the simulator
actual val systemLanguage: String get() = if ((NSLocale.preferredLanguages.firstOrNull() as? String)?.startsWith("ar") == true) "ar" else "en"
actual val canBlockScreenshots = false
actual val coverWhenInactive = true

private fun folder(): String {
    val url = NSFileManager.defaultManager.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask, null, true, null)!!
    // Cached bank data stays out of iCloud and computer backups.
    url.setResourceValue(true, NSURLIsExcludedFromBackupKey, null)
    return url.path!!
}

actual fun platformModule() = module {
    single<Vault> { KeychainVault() }
    single<BiometricLock> { KeychainBiometricLock() }
    single { pbkdf2 }
    single { ecdsaCheck }
    single<Phone> { IosPhone() }
    single<Sharing> { IosSharing() }
    single<PhoneReminders> { IosReminders() }
    single<HttpClientEngine> { Darwin.create() }
    single<DataStore<Preferences>> { PreferenceDataStoreFactory.createWithPath { "${folder()}/settings.preferences_pb".toPath() } }
    single<RoomDatabase.Builder<SnapshotDatabase>> { Room.databaseBuilder<SnapshotDatabase>("${folder()}/snapshots.db") }
}

class IosPhone : Phone {
    private var online = true
    private val monitor = nw_path_monitor_create()
    init { nw_path_monitor_set_update_handler(monitor) { online = nw_path_get_status(it) == nw_path_status_satisfied }; nw_path_monitor_set_queue(monitor, dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.convert(), 0u)); nw_path_monitor_start(monitor) }
    override val name: String get() = UIDevice.currentDevice.model
    override val platform = "iOS"
    override fun hasNetwork() = online
    override fun neverSent(error: Throwable) = (error as? DarwinHttpRequestException)?.origin?.code in setOf(NSURLErrorCannotFindHost, NSURLErrorCannotConnectToHost, NSURLErrorDNSLookupFailed, NSURLErrorNotConnectedToInternet)
}

internal fun topController(): UIViewController? {
    var c = (UIApplication.sharedApplication.connectedScenes.firstOrNull { it is UIWindowScene } as? UIWindowScene)?.windows?.filterIsInstance<UIWindow>()?.firstOrNull { it.isKeyWindow() }?.rootViewController
    while (c?.presentedViewController != null) c = c.presentedViewController
    return c
}

class IosSharing : Sharing {
    private fun show(item: Any) {
        val top = topController() ?: return
        val sheet = UIActivityViewController(listOf(item), null)
        sheet.popoverPresentationController?.let { it.sourceView = top.view; it.sourceRect = CGRectMake(20.0, 60.0, 1.0, 1.0) }
        top.presentViewController(sheet, true, null)
    }
    override fun text(text: String) = show(text)
    override fun file(name: String, mime: String, bytes: ByteArray) { val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + name); if (bytes.toData().writeToURL(url, true)) show(url) }
    private fun open(address: String) { NSURL.URLWithString(address)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) } }
    override fun email(address: String, subject: String) = open("mailto:$address?subject=" + ((subject as NSString).stringByAddingPercentEncodingWithAllowedCharacters(NSCharacterSet.alphanumericCharacterSet) ?: ""))
    override fun appSettings() = open(UIApplicationOpenSettingsURLString)
}

class IosReminders : PhoneReminders {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()
    override suspend fun allowed(): Boolean = suspendCancellableCoroutine { next -> center.getNotificationSettingsWithCompletionHandler { next.resume(it?.authorizationStatus == UNAuthorizationStatusAuthorized) } }
    override suspend fun ask(): Boolean = suspendCancellableCoroutine { next -> center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { ok, _ -> next.resume(ok) } }
    override fun plan(reminders: List<PhoneReminder>) {
        center.removeAllPendingNotificationRequests()
        val now = NSDate().timeIntervalSince1970
        reminders.forEach { r ->
            val wait = r.atEpochMillis / 1000.0 - now
            if (wait < 1) return@forEach
            val content = UNMutableNotificationContent().apply { setTitle(r.title); setBody(r.text); setSound(UNNotificationSound.defaultSound) }
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(r.id, content, UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(wait, false)), null)
        }
    }
}

actual fun setProcessLanguage(code: String) = NSUserDefaults.standardUserDefaults.setObject(listOf(code), "AppleLanguages")
@Composable
actual fun ProvideLanguage(code: String, content: @Composable () -> Unit) { remember(code) { setProcessLanguage(code); code }; content() }

@Composable
actual fun rememberReduceMotion(): Boolean = remember { UIAccessibilityIsReduceMotionEnabled() }
/** iOS cannot block screenshots. The app switcher is covered in the app itself. */
@Composable actual fun SecureScreen(on: Boolean) {}
@Composable
actual fun BrightScreen() = DisposableEffect(Unit) { val before = UIScreen.mainScreen.brightness; UIScreen.mainScreen.brightness = 1.0; onDispose { UIScreen.mainScreen.brightness = before } }
actual fun setStatusBarIcons(light: Boolean) { UIApplication.sharedApplication.setStatusBarStyle(if (light) UIStatusBarStyleLightContent else UIStatusBarStyleDarkContent, true) }

@Composable
actual fun rememberCameraPermission(): CameraPermission {
    fun now() = when {
        AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) == null -> CameraAccess.NoCamera
        else -> when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) { AVAuthorizationStatusAuthorized -> CameraAccess.Allowed; AVAuthorizationStatusNotDetermined -> CameraAccess.Unknown; else -> CameraAccess.Refused }
    }
    var access by remember { mutableStateOf(now()) }
    LifecycleResumeEffect(Unit) { access = now(); onPauseOrDispose { } }
    return CameraPermission(access) { AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { _ -> dispatch_async(dispatch_get_main_queue()) { access = now() } } }
}

private class CodeReader(val found: (String) -> Unit) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
    override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
        (didOutputMetadataObjects.firstOrNull() as? AVMetadataMachineReadableCodeObject)?.stringValue?.let(found)
    }
}
private class PreviewUIView : UIView(CGRectZero.readValue()) {
    var preview: AVCaptureVideoPreviewLayer? = null
    override fun layoutSubviews() { super.layoutSubviews(); preview?.setFrame(bounds) }
}

/** Reads codes on the phone. No picture is saved or sent. */
@Composable
actual fun QrCamera(torch: Boolean, onCode: (String) -> Unit, modifier: Modifier) {
    val found by rememberUpdatedState(onCode)
    val reader = remember { CodeReader { found(it) } }
    val device = remember { AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) }
    val session = remember {
        AVCaptureSession().apply {
            val input = device?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, null) }
            if (input != null && canAddInput(input)) {
                addInput(input)
                val output = AVCaptureMetadataOutput()
                if (canAddOutput(output)) { addOutput(output); output.setMetadataObjectsDelegate(reader, dispatch_get_main_queue()); output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode) }
            }
        }
    }
    DisposableEffect(Unit) {
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_HIGH.convert(), 0u)) { session.startRunning() }
        onDispose { dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_HIGH.convert(), 0u)) { session.stopRunning() } }
    }
    LaunchedEffect(torch) { if (device?.hasTorch == true && device.lockForConfiguration(null)) { device.torchMode = if (torch) AVCaptureTorchModeOn else AVCaptureTorchModeOff; device.unlockForConfiguration() } }
    UIKitView(factory = { PreviewUIView().apply { val l = AVCaptureVideoPreviewLayer(session = session); l.videoGravity = AVLayerVideoGravityResizeAspectFill; layer.addSublayer(l); preview = l } }, modifier = modifier)
}

actual fun ImageBitmap.toPng(): ByteArray = Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes
