package com.kanz

import com.kanz.core.*
import com.kanz.data.*
import com.kanz.domain.*
import com.kanz.platform.*
import io.ktor.client.engine.mock.*
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.*
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeVault : Vault {
    val values = mutableMapOf<String, String>()
    override fun get(name: String) = values[name]
    override fun put(name: String, value: String) { values[name] = value }
    override fun remove(name: String) { values.remove(name) }
    override fun clear() = values.clear()
    override fun seal(plain: ByteArray) = plain.reversedArray()
    override fun open(sealed: ByteArray): ByteArray? = sealed.reversedArray()
}

class FakeDao : SnapshotDao {
    val rows = mutableMapOf<String, SnapshotEntity>()
    override suspend fun find(name: String) = rows[name]
    override suspend fun save(row: SnapshotEntity) { rows[row.name] = row }
    override suspend fun clear() = rows.clear()
}

class FakeBiometrics : BiometricLock {
    override val kind = BiometricKind.Fingerprint
    var next: BiometricLock.Result = BiometricLock.Result.Cancelled
    override suspend fun store(secret: String, prompt: String) = true.also { next = BiometricLock.Result.Secret(secret) }
    override suspend fun read(prompt: String) = next
    override fun clear() { next = BiometricLock.Result.Unusable }
}

class NeverSent : Exception()
class FakePhone(var online: Boolean = true) : Phone {
    override val name = "Test phone"; override val platform = "test"
    override fun hasNetwork() = online
    override fun neverSent(error: Throwable) = generateSequence(error) { it.cause }.any { it is NeverSent }
}

class FakeSettings : SettingsRepository {
    override val settings = MutableStateFlow(AppSettings("en"))
    override suspend fun load() = Unit
    override suspend fun change(edit: (AppSettings) -> AppSettings) = settings.update(edit)
}

object NoReminders : PhoneReminders {
    override suspend fun allowed() = false
    override suspend fun ask() = false
    override fun plan(reminders: List<PhoneReminder>) = Unit
}

class FakeClock(var now: Instant = Instant.parse("2026-12-30T09:00:00Z")) : Clock {
    override fun now() = now
    fun pass(time: Duration) { now += time }
}

val user = UserDto("u1", "KZTEST2345", "Test Person", "test@kanz.test", null, "en", isDemo = false, hasPin = true, hasBiometric = false, pinChangedAt = null)
val tokens = Tokens("access-1", "refresh-1")

fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) = respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
inline fun <reified T> MockRequestHandleScope.answer(value: T) = json(KanzJson.encodeToString(value))
fun MockRequestHandleScope.refuse(code: ErrorCode, status: HttpStatusCode) = json(KanzJson.encodeToString(ApiError(code, code.name)), status)
val HttpRequestData.path get() = url.encodedPath.removePrefix("/v1/")
suspend fun HttpRequestData.text() = body.toByteArray().decodeToString()

/** The real data layer on top of a pretend server. */
class TestApp(scope: CoroutineScope, dispatcher: CoroutineDispatcher, server: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) {
    val vault = FakeVault(); val dao = FakeDao(); val phone = FakePhone(); val clock = FakeClock(); val biometrics = FakeBiometrics()
    val tokenStore = TokenStore(vault)
    val requests = mutableListOf<HttpRequestData>()
    val api = ApiClient(MockEngine(MockEngineConfig().apply { this.dispatcher = dispatcher; addHandler { requests += it; server(it) } }), "https://kanz.test", tokenStore, phone) { "en" }
    val feeds = Feeds(SnapshotStore(dao, vault), scope)
    val session = SessionManager(api, tokenStore, vault, biometrics, { pin, salt -> pin.encodeToByteArray() + salt }, feeds, phone, FakeSettings(), NoReminders, scope, dispatcher, clock)
    val accounts = RemoteAccountRepository(api, feeds); val transfers = RemoteTransferRepository(api, feeds)
}
