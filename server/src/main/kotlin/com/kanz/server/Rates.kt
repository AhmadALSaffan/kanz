package com.kanz.server

import com.kanz.core.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.*
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*
import org.slf4j.LoggerFactory

/** Countries offered for sending abroad, with their currency. */
object Corridors {
    val currencyOf: Map<String, String> = mapOf(
        "EG" to "EGP", "IN" to "INR", "PK" to "PKR", "BD" to "BDT", "PH" to "PHP", "ID" to "IDR", "LK" to "LKR", "NP" to "NPR",
        "JO" to "JOD", "AE" to "AED", "KW" to "KWD", "BH" to "BHD", "QA" to "QAR", "OM" to "OMR", "MA" to "MAD", "TN" to "TND", "TR" to "TRY",
        "GB" to "GBP", "US" to "USD", "CA" to "CAD", "AU" to "AUD", "CH" to "CHF", "SE" to "SEK", "JP" to "JPY", "CN" to "CNY", "MY" to "MYR", "SG" to "SGD", "KR" to "KRW", "ZA" to "ZAR", "KE" to "KES",
        "DE" to "EUR", "FR" to "EUR", "ES" to "EUR", "IT" to "EUR", "NL" to "EUR", "IE" to "EUR", "AT" to "EUR", "BE" to "EUR", "PT" to "EUR", "GR" to "EUR", "FI" to "EUR",
    )
}

fun interface RateSource {
    /** Units of each currency per one riyal, times a million, and the time the provider published them. */
    suspend fun fetch(): Pair<Instant, Map<String, Long>>
}

/** open.er-api.com: free, no key, covers the riyal, published once a day. */
class OpenErApi(private val url: String) : RateSource {
    private val http = HttpClient(CIO)
    override suspend fun fetch(): Pair<Instant, Map<String, Long>> {
        val json = Json.parseToJsonElement(http.get(url).bodyAsText()).jsonObject
        check(json["result"]?.jsonPrimitive?.content == "success" && json["base_code"]?.jsonPrimitive?.content == "SAR") { "Unexpected rate answer" }
        val rates = json.getValue("rates").jsonObject.mapValues { BigDecimal(it.value.jsonPrimitive.content).movePointRight(6).toLong() }.filterValues { it > 0 }
        return Instant.ofEpochSecond(json.getValue("time_last_update_unix").jsonPrimitive.long) to rates
    }
}

class RateService(private val db: Db, private val ledger: Ledger, private val source: RateSource?) {
    private val log = LoggerFactory.getLogger("Rates")
    private fun fresh(at: Instant) = Duration.between(at, ledger.now()) <= Duration.ofHours(Rules.RATE_MAX_AGE_HOURS.toLong())

    suspend fun refresh() {
        val (at, rates) = try { source?.fetch() ?: return } catch (e: Exception) { log.warn("Rates not updated: {}", e.javaClass.simpleName); return }
        db.tx {
            rates.filterKeys { it in Corridors.currencyOf.values }.forEach { (code, micros) ->
                FxRates.upsert(FxRates.currency) { it[currency] = code; it[rateMicros] = micros; it[rateAt] = at.db() }
            }
        }
    }
    /** Call inside a transaction. */
    fun usable(currency: String): Long {
        val row = FxRates.selectAll().where { FxRates.currency eq currency }.singleOrNull() ?: refuse(ErrorCode.RATE_MISSING)
        if (!fresh(row[FxRates.rateAt].toInstant())) refuse(ErrorCode.RATE_TOO_OLD)
        return row[FxRates.rateMicros]
    }
    suspend fun all(): RatesDto = db.tx {
        val rows = FxRates.selectAll().associate { it[FxRates.currency] to (it[FxRates.rateMicros] to it[FxRates.rateAt].toInstant()) }
        val rates = Corridors.currencyOf.mapNotNull { (country, currency) -> rows[currency]?.let { RateDto(currency, country, it.first, java.util.Currency.getInstance(currency).defaultFractionDigits.coerceIn(0, 2)) } }
        val at = rows.values.minOfOrNull { it.second }
        RatesDto(rates, at?.db()?.api(), at != null && fresh(at))
    }
    suspend fun recipients(caller: Caller): List<AbroadRecipientDto> = db.tx {
        AbroadRecipients.selectAll().where { AbroadRecipients.userId eq caller.userId }.orderBy(AbroadRecipients.createdAt, SortOrder.DESC)
            .map { AbroadRecipientDto(it[AbroadRecipients.id], it[AbroadRecipients.name], it[AbroadRecipients.country], it[AbroadRecipients.currency], it[AbroadRecipients.last4]) }
    }
    /** The account digits are made up here. Kanz never asks for a real bank account. */
    suspend fun addRecipient(caller: Caller, r: NewAbroadRecipientRequest): AbroadRecipientDto {
        val name = checkText(r.name, Rules.NAME_MAX, "name"); val currency = Corridors.currencyOf[r.country] ?: throw ApiException(ErrorCode.VALIDATION, fields = mapOf("country" to "invalid"))
        val dto = AbroadRecipientDto(Ids.new(), name, r.country, currency, Ids.digits(4))
        db.tx {
            if (AbroadRecipients.selectAll().where { AbroadRecipients.userId eq caller.userId }.count() >= 50) refuse(ErrorCode.CONFLICT)
            AbroadRecipients.insert { it[id] = dto.id; it[userId] = caller.userId; it[AbroadRecipients.name] = name; it[country] = dto.country; it[AbroadRecipients.currency] = currency; it[last4] = dto.last4; it[createdAt] = ledger.now().db() }
        }
        return dto
    }
    suspend fun removeRecipient(caller: Caller, id: String) = db.tx { if (AbroadRecipients.deleteWhere { (AbroadRecipients.id eq id) and (userId eq caller.userId) } == 0) refuse(ErrorCode.NOT_FOUND) }
}
