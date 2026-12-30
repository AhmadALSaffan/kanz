package com.kanz.server

import com.kanz.core.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.*
import java.time.*
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import org.testcontainers.postgresql.PostgreSQLContainer

class TestClock(var now: Instant = Instant.parse("2026-12-15T09:00:00Z")) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?) = this
    override fun instant() = now
    fun advance(d: Duration) { now += d }
}
class FakeMail : EmailSender {
    data class Message(val to: String, val subject: String, val body: String)
    val sent = CopyOnWriteArrayList<Message>()
    var down = false
    override suspend fun send(to: String, subject: String, body: String) { if (down) error("down"); sent += Message(to, subject, body) }
    override suspend fun probe() { if (down) error("down") }
    fun code(to: String) = Regex("""\d{6}""").find(sent.last { it.to == to }.body)!!.value
}

object Postgres {
    const val APP_PASSWORD = "app-password"
    private val container by lazy {
        PostgreSQLContainer("postgres:18.7-alpine").withUsername("kanz_admin").withPassword("admin").withDatabaseName("kanz").apply {
            start()
            createConnection("").use { it.createStatement().execute("create role kanz_app login password '$APP_PASSWORD'") }
        }
    }
    val url: String get() = container.jdbcUrl
    fun config() = Config(0, url, "kanz_app", APP_PASSWORD, "kanz_admin", "admin", "test-secret-test-secret-test-secret", "localhost", 0, null, null, "kanz@kanz.test", true, "demo@kanz.test", "Kanz@2027", emptySet(), null)
    fun connect(user: String, password: String): java.sql.Connection = java.sql.DriverManager.getConnection(url, user, password)
}

class Person(val http: HttpClient, val email: String, var tokens: Tokens, val user: UserDto, val pin: String) {
    val approval get() = Approval(pin = pin)
    suspend fun call(method: HttpMethod, path: String, body: Any? = null): HttpResponse = http.request("/v1$path") {
        this.method = method; bearerAuth(tokens.accessToken)
        if (body != null) { contentType(ContentType.Application.Json); setBody(body) }
    }
    suspend fun get(path: String) = call(HttpMethod.Get, path)
    suspend fun post(path: String, body: Any? = null) = call(HttpMethod.Post, path, body)
    suspend fun home(): HomeDto = get("/home").body()
    suspend fun main() = home().main
    suspend fun fund(riyals: Long, account: String? = null): PaymentResult = post("/add-money", AddMoneyRequest(Money.riyals(riyals), account ?: main().id, key(), approval)).ok()
    suspend fun transfer(to: Person, amount: Money, key: String = key(), pin: String = this.pin) = post("/transfers", TransferRequest(main().id, to.user.id, amount, null, key, Approval(pin = pin)))
}
fun key() = Ids.new()
suspend inline fun <reified T> HttpResponse.ok(): T { assertEquals(HttpStatusCode.OK, status, if (status == HttpStatusCode.OK) "" else body<ApiError>().toString()); return body() }
suspend fun HttpResponse.refused(code: ErrorCode): ApiError { val e = body<ApiError>(); assertEquals(code, e.code); assertEquals(code.status, status); return e }

class Kanz(val http: HttpClient, val services: Services, val clock: TestClock, val mail: FakeMail) {
    suspend fun post(path: String, body: Any) = http.post("/v1$path") { contentType(ContentType.Application.Json); setBody(body) }
    val phone = DeviceInfo("Test phone", "android")
    suspend fun person(name: String = "Test Person", pin: String = "2580"): Person {
        val email = "u${Ids.new()}@example.com"
        post("/auth/sign-up", SignUpRequest(name, email, PASSWORD, "en")).ok<CodeSent>()
        val signedIn = post("/auth/verify-email", VerifyEmailRequest(email, mail.code(email), PASSWORD, phone)).ok<SignedIn>()
        return Person(http, email, signedIn.tokens, signedIn.user, pin).also { assertEquals(HttpStatusCode.NoContent, it.post("/me/pin", SetPinRequest(pin)).status) }
    }
    /** Access tokens last 15 minutes, so people sign in again after the clock jumps. The PIN stays while the session does. */
    suspend fun travel(to: Instant, vararg people: Person) {
        clock.now = to
        people.forEach { p ->
            val refreshed = post("/auth/refresh", RefreshRequest(p.tokens.refreshToken))
            p.tokens = if (refreshed.status == HttpStatusCode.OK) refreshed.body() else post("/auth/login", LoginRequest(p.email, PASSWORD, phone)).ok<SignedIn>().tokens
        }
    }
    /** Ends the short per-client limits between steps of long tests. */
    fun skip(d: Duration) = clock.advance(d)
}
const val PASSWORD = "correct horse 42"

fun kanzTest(rates: RateSource? = null, config: Config = Postgres.config(), block: suspend Kanz.() -> Unit) = testApplication {
    val clock = TestClock(); val mail = FakeMail()
    Db(config).use { db ->
        val services = Services(config, db, mail, rates, clock)
        application { kanz(services) }
        val http = createClient { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false }) } }
        Kanz(http, services, clock, mail).block()
    }
}
