package com.kanz.server

import com.kanz.core.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.*
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.*
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import java.time.Clock
import java.time.Duration
import java.time.ZoneId
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.select

/** All parts of the server, wired once. Constructor injection keeps every service testable. */
class Services(val config: Config, val db: Db, val mail: EmailSender, rateSource: RateSource?, clock: Clock) {
    val limiter = RateLimiter(clock)
    val ledger = Ledger(clock)
    val access = Access(ledger)
    val notices = NoticeService(db, ledger)
    val cards = CardService(db, ledger, notices, config)
    val auth = AuthService(config, db, ledger, access, notices, cards, mail, limiter)
    val photos = PhotoService(db, auth, PhotoSigner(config.secret), limiter)
    val payments = Payments(db, ledger, auth, notices, access, limiter)
    val rates = RateService(db, ledger, rateSource)
    val goals = GoalService(db, ledger, access, notices)
    val transfers = Transfers(ledger, access, payments, notices, goals, rates)
    val bills = BillService(db, ledger, access, payments, cards)
    val government = GovernmentService(db, ledger, access, payments)
    val spending = SpendingService(db, ledger, access)
    val contacts = ContactService(db, ledger, access, limiter)
    val family = FamilyService(db, ledger, access, notices)
    val requests = RequestService(db, ledger, access, notices, payments, transfers, limiter)
    val demo = DemoService(config, db, ledger, access, auth, cards, goals, bills, notices, limiter)
    val scheduler = Scheduler(db, ledger, access, bills, transfers, notices, rates)

    suspend fun home(caller: Caller) = db.tx {
        val main = access.mainAccount(caller.userId)
        HomeDto(
            access.account(main), family.summary(caller), spending.thisMonth(caller, main),
            goals.list(caller.userId, caller.zone).sortedByDescending { it.saved.percentOf(it.target) }.take(2),
            ledger.list(Ledger.Filter(listOf(main)), 5).items, notices.unread(caller.userId), requests.pending(caller),
        )
    }
    fun accountsOf(caller: Caller) = Members.select(Members.accountId).where { Members.userId eq caller.userId }.map { it[Members.accountId] }

    /**
     * The real client address. X-Forwarded-For is believed only from our own proxy, and only its last value,
     * because that is the one the proxy added itself.
     */
    fun client(call: ApplicationCall): String {
        val peer = call.request.local.remoteAddress
        if (peer !in config.trustedProxies) return peer
        return call.request.headers.getAll(HttpHeaders.XForwardedFor)?.lastOrNull()?.substringAfterLast(',')?.trim()?.takeIf { it.isNotEmpty() } ?: peer
    }
}

/** `migrate` only prepares the database and stops. Anything else starts the server. */
fun main(args: Array<String>) {
    if (args.firstOrNull() == "migrate") {
        val env = System.getenv()
        return Db.migrate(env.getValue("DB_URL"), env.getValue("DB_ADMIN_USER"), env.getValue("DB_ADMIN_PASSWORD"), env.getValue("DB_USER"))
    }
    val config = Config.fromEnv()
    val services = Services(config, Db(config), SmtpEmailSender(config), config.ratesUrl?.let(::OpenErApi), Clock.systemUTC())
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") {
        kanz(services)
        monitor.subscribe(ApplicationStarted) { services.scheduler.start(this) }
    }.start(wait = true)
}

fun Application.kanz(services: Services) {
    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }) }
    install(DefaultHeaders) {
        header("X-Content-Type-Options", "nosniff"); header("Cache-Control", "no-store")
        header("Content-Security-Policy", "default-src 'none'"); header("Strict-Transport-Security", "max-age=31536000"); header(HttpHeaders.Server, "kanz")
    }
    // Method, path without query and status. Never bodies, headers or search text.
    install(CallLogging) { filter { it.request.path() != "/health" }; format { "${it.request.httpMethod.value} ${it.request.path()} ${it.response.status()?.value}" } }
    intercept(ApplicationCallPipeline.Plugins) {
        // Only a profile picture may be bigger: just under 1 MB, a third more in base64.
        val most = if (call.request.path() == "/v1/me/photo") 1_400_000L else 64 * 1024L
        if ((call.request.contentLength() ?: 0) > most || call.request.headers[HttpHeaders.TransferEncoding] != null && call.request.contentLength() == null) {
            call.respond(HttpStatusCode.PayloadTooLarge, ApiError(ErrorCode.VALIDATION, "Request too large")); finish(); return@intercept
        }
        try { services.limiter.check("all", services.client(call), 600, Duration.ofMinutes(1)) } catch (e: ApiException) {
            call.respond(e.code.status, ApiError(e.code, "Too many requests", details = e.details)); finish()
        }
    }
    install(StatusPages) {
        exception<ApiException> { call, e -> call.respond(e.code.status, ApiError(e.code, e.code.name.lowercase().replace('_', ' '), e.fields, e.details)) }
        exception<BadRequestException> { call, _ -> call.respond(HttpStatusCode.BadRequest, ApiError(ErrorCode.VALIDATION, "Invalid request")) }
        exception<UnsupportedMediaTypeException> { call, _ -> call.respond(HttpStatusCode.UnsupportedMediaType, ApiError(ErrorCode.VALIDATION, "Send JSON")) }
        exception<Throwable> { call, e ->
            call.application.log.error("Unexpected error on ${call.request.httpMethod.value} ${call.request.path()}", e)
            call.respond(HttpStatusCode.InternalServerError, ApiError(ErrorCode.INTERNAL, "Something went wrong"))
        }
        status(HttpStatusCode.NotFound) { call, status -> call.respond(status, ApiError(ErrorCode.NOT_FOUND, "Not found")) }
    }
    install(Authentication) {
        jwt {
            verifier(services.auth.verifier)
            validate { credential ->
                val user = credential.payload.subject ?: return@validate null
                val session = credential.payload.getClaim("sid").asString() ?: return@validate null
                val zone = request.headers["X-Time-Zone"]?.let { try { ZoneId.of(it) } catch (e: Exception) { null } }
                services.auth.caller(user, session, zone, services.client(this))
            }
            challenge { _, _ -> call.respond(HttpStatusCode.Unauthorized, ApiError(ErrorCode.UNAUTHORIZED, "Sign in first")) }
        }
    }
    kotlinx.coroutines.runBlocking { services.demo.prepareTemplate() }
    routing { api(services) }
}
