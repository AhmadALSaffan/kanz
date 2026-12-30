package com.kanz.platform

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.*
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.room.RoomDatabase
import com.kanz.data.SnapshotDatabase
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import okio.Path.Companion.toOkioPath
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

private lateinit var app: Context
fun initPlatform(context: Context) { app = context.applicationContext }

actual val isDebugBuild get() = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
/** The PC, for development. A real phone reaches it through the cable or wireless debugging: adb reverse tcp:8080 tcp:8080 */
actual val defaultServerUrl get() = if (Build.HARDWARE in setOf("ranchu", "goldfish")) "http://10.0.2.2:8080" else "http://127.0.0.1:8080"
actual val systemLanguage: String get() = if (android.content.res.Resources.getSystem().configuration.locales[0].language == "ar") "ar" else "en"
actual val canBlockScreenshots = true
actual val coverWhenInactive = Build.VERSION.SDK_INT < 33

actual fun platformModule() = module {
    single<Vault> { KeystoreVault(androidContext()) }
    single<BiometricLock> { KeystoreBiometricLock(androidContext()) }
    single { pbkdf2 }
    single { ecdsaCheck }
    single<Phone> { AndroidPhone(androidContext()) }
    single<Sharing> { AndroidSharing(androidContext()) }
    single<PhoneReminders> { AndroidReminders(androidContext()) }
    single<HttpClientEngine> { OkHttp.create() }
    single<DataStore<Preferences>> { val c = androidContext(); PreferenceDataStoreFactory.createWithPath { c.filesDir.resolve("settings.preferences_pb").toOkioPath() } }
    single<RoomDatabase.Builder<SnapshotDatabase>> { val c = androidContext(); Room.databaseBuilder<SnapshotDatabase>(c, c.getDatabasePath("snapshots.db").absolutePath) }
}

class AndroidPhone(private val context: Context) : Phone {
    override val name: String get() = (Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL).take(60)
    override val platform = "Android"
    override fun hasNetwork(): Boolean { val m = context.getSystemService(ConnectivityManager::class.java); return m.getNetworkCapabilities(m.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }
    override fun neverSent(error: Throwable) = generateSequence(error) { it.cause }.take(5).any { it is ConnectException || it is UnknownHostException || it is NoRouteToHostException }
}

class AndroidSharing(private val context: Context) : Sharing {
    private fun start(intent: Intent) { runCatching { (CurrentActivity.value ?: context).startActivity(intent.apply { if (CurrentActivity.value == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) } }
    override fun text(text: String) = start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    override fun file(name: String, mime: String, bytes: ByteArray) {
        val folder = File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(folder, name).apply { writeBytes(bytes) })
        start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(name, uri) }, null))
    }
    override fun email(address: String, subject: String) = start(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_EMAIL, arrayOf(address)).putExtra(Intent.EXTRA_SUBJECT, subject))
    override fun appSettings() = start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}

/** Set by the activity, which owns the system's permission dialog. */
object NotificationPermission {
    private var launcher: ActivityResultLauncher<String>? = null
    private var answer: CompletableDeferred<Boolean>? = null
    fun attach(l: ActivityResultLauncher<String>) { launcher = l }
    fun answered(ok: Boolean) { answer?.complete(ok); answer = null }
    suspend fun ask(): Boolean { val l = launcher ?: return false; answer?.complete(false); val a = CompletableDeferred<Boolean>(); answer = a; l.launch(Manifest.permission.POST_NOTIFICATIONS); return a.await() }
}

class AndroidReminders(private val context: Context) : PhoneReminders {
    private val file = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    override suspend fun allowed() = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    override suspend fun ask() = allowed() || NotificationPermission.ask()
    override fun plan(reminders: List<PhoneReminder>) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        file.getStringSet("ids", emptySet())!!.forEach { alarms.cancel(intent(PhoneReminder(it, "", "", 0))) }
        reminders.forEach { alarms.setWindow(AlarmManager.RTC_WAKEUP, it.atEpochMillis, 30 * 60_000L, intent(it)) }
        file.edit { putStringSet("ids", reminders.map { it.id }.toSet()) }
    }
    private fun intent(r: PhoneReminder) = PendingIntent.getBroadcast(context, r.id.hashCode(), Intent(context, ReminderReceiver::class.java).setAction(r.id).putExtra("title", r.title).putExtra("text", r.text), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val icon = context.resources.getIdentifier("ic_notification", "drawable", context.packageName)
        manager.createNotificationChannel(NotificationChannel("bills", context.getString(context.resources.getIdentifier("channel_bills", "string", context.packageName)), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, context.packageManager.getLaunchIntentForPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(intent.action.hashCode(), NotificationCompat.Builder(context, "bills").setSmallIcon(icon).setColor(0xFF8E1A2E.toInt()).setContentTitle(intent.getStringExtra("title")).setContentText(intent.getStringExtra("text"))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build())
    }
}

actual fun setProcessLanguage(code: String) = Locale.setDefault(Locale.forLanguageTag(code))
@Composable
actual fun ProvideLanguage(code: String, content: @Composable () -> Unit) {
    val base = LocalConfiguration.current
    val configuration = remember(base, code) { val locale = Locale.forLanguageTag(code); Locale.setDefault(locale); android.content.res.Configuration(base).apply { setLocale(locale) } }
    CompositionLocalProvider(LocalConfiguration provides configuration, content = content)
}

@Composable
actual fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

@Composable
actual fun SecureScreen(on: Boolean) = DisposableEffect(on) {
    val window = CurrentActivity.value?.window
    if (on) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    onDispose { if (on) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
}
@Composable
actual fun BrightScreen() = DisposableEffect(Unit) {
    val window = CurrentActivity.value?.window
    fun set(value: Float) { window?.let { it.attributes = it.attributes.apply { screenBrightness = value } } }
    set(1f)
    onDispose { set(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
}
actual fun setStatusBarIcons(light: Boolean) { CurrentActivity.value?.window?.let { WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars = !light } }

actual fun ImageBitmap.toPng(): ByteArray = ByteArrayOutputStream().also { out ->
    val source = asAndroidBitmap(); (if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source).compress(Bitmap.CompressFormat.PNG, 100, out)
}.toByteArray()
