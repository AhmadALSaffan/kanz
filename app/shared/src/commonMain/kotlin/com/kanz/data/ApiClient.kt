package com.kanz.data

import com.kanz.core.*
import com.kanz.domain.*
import com.kanz.platform.Phone
import com.kanz.platform.Vault
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.network.sockets.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone

/** Tokens live only in the vault. */
class TokenStore(private val vault: Vault) {
    private var cached: Tokens? = null
    var tokens: Tokens?
        get() = cached ?: vault.get("tokens")?.let { runCatching { KanzJson.decodeFromString<Tokens>(it) }.getOrNull() }.also { cached = it }
        set(value) { cached = value; if (value == null) vault.remove("tokens") else vault.put("tokens", KanzJson.encodeToString(value)) }
}

/** The only class that talks to the server. Never logs requests. */
class ApiClient(engine: HttpClientEngine, private val baseUrl: String, private val tokenStore: TokenStore, private val phone: Phone, private val language: () -> String) {
    private val http = HttpClient(engine) {
        expectSuccess = false
        install(ContentNegotiation) { json(KanzJson) }
        install(HttpTimeout) { requestTimeoutMillis = 20_000; connectTimeoutMillis = 8_000; socketTimeoutMillis = 20_000 }
        defaultRequest { url(baseUrl.trimEnd('/') + "/v1/"); contentType(ContentType.Application.Json); header("X-Time-Zone", TimeZone.currentSystemDefault().id); header(HttpHeaders.AcceptLanguage, language()) }
    }
    private val refreshing = Mutex()
    private val problem = MutableStateFlow<Problem?>(null)
    /** Null while the server answers. */
    val connection: StateFlow<Problem?> = problem
    private val ended = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** The server no longer accepts this phone: signed out from another one, or expired. */
    val sessionEnded: SharedFlow<Unit> = ended

    suspend inline fun <reified T> get(path: String, vararg query: Pair<String, String?>): Outcome<T> = call(HttpMethod.Get, path, null, query.toList()) { it.body<T>() }
    suspend inline fun <reified T> post(path: String, body: Any? = null, money: Boolean = false): Outcome<T> = call(HttpMethod.Post, path, body, money = money) { it.body<T>() }
    suspend inline fun <reified T> put(path: String, body: Any): Outcome<T> = call(HttpMethod.Put, path, body) { it.body<T>() }
    suspend inline fun <reified T> patch(path: String, body: Any): Outcome<T> = call(HttpMethod.Patch, path, body) { it.body<T>() }
    suspend fun send(path: String, body: Any? = null): Outcome<Unit> = call(HttpMethod.Post, path, body) { }
    suspend fun delete(path: String): Outcome<Unit> = call(HttpMethod.Delete, path, null) { }
    suspend fun bytes(path: String, vararg query: Pair<String, String?>): Outcome<ByteArray> = call(HttpMethod.Get, path, null, query.toList()) { it.bodyAsBytes() }

    suspend fun <T> call(method: HttpMethod, path: String, body: Any?, query: List<Pair<String, String?>> = emptyList(), money: Boolean = false, read: suspend (HttpResponse) -> T): Outcome<T> {
        val open = path.startsWith("auth/")
        try {
            val used = if (open) null else tokenStore.tokens
            var response = request(method, path, body, query, used)
            if (!open && used != null && response.status == HttpStatusCode.Unauthorized && error(response).code == ErrorCode.UNAUTHORIZED) {
                val fresh = refresh(used) ?: return Outcome.Failed(Problem.Refused(ApiError(ErrorCode.UNAUTHORIZED, "")))
                response = request(method, path, body, query, fresh)
            }
            // A proxy in front of a stopped server answers with one of these.
            if (response.status.value in 502..504 && error(response).code == ErrorCode.INTERNAL) return down()
            problem.value = null
            return if (response.status.isSuccess()) Outcome.Ok(read(response)) else Outcome.Failed(Problem.Refused(error(response)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ServerDown) {
            return down()
        } catch (e: Exception) {
            val sent = !(e is ConnectTimeoutException || phone.neverSent(e))
            if (sent && money) return Outcome.Failed(Problem.Unclear)
            val network = !sent || e is HttpRequestTimeoutException || e is SocketTimeoutException || e is kotlinx.io.IOException
            return if (network) down() else Outcome.Failed(Problem.Unknown)
        }
    }

    private class ServerDown : Exception()
    private fun down(): Outcome.Failed { val p = if (phone.hasNetwork()) Problem.ServerOff else Problem.PhoneOffline; problem.value = p; return Outcome.Failed(p) }
    private suspend fun error(response: HttpResponse): ApiError = runCatching { KanzJson.decodeFromString<ApiError>(response.bodyAsText()) }.getOrElse { ApiError(ErrorCode.INTERNAL, "") }

    private suspend fun request(m: HttpMethod, path: String, content: Any?, query: List<Pair<String, String?>>, tokens: Tokens?) = http.request(path) {
        method = m
        query.forEach { (k, v) -> if (!v.isNullOrEmpty()) parameter(k, v) }
        tokens?.let { bearerAuth(it.accessToken) }
        content?.let { setBody(it) }
    }

    /** Refresh tokens work once, so only one refresh runs at a time and the others use its result. */
    private suspend fun refresh(used: Tokens): Tokens? = refreshing.withLock {
        val now = tokenStore.tokens ?: return null
        if (now.accessToken != used.accessToken) return now
        val response = request(HttpMethod.Post, "auth/refresh", RefreshRequest(now.refreshToken), emptyList(), null)
        when {
            response.status.isSuccess() -> response.body<Tokens>().also { tokenStore.tokens = it }
            response.status == HttpStatusCode.Unauthorized -> { ended.tryEmit(Unit); null }
            else -> throw ServerDown()
        }
    }
}
