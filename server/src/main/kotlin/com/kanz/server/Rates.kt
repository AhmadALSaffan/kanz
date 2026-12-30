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

/** Every country whose currency has a published rate. Only North Korea is missing: nobody publishes one for its won. */
object Corridors {
    val currencyOf: Map<String, String> = """
        AED=AE AFN=AF ALL=AL AMD=AM AOA=AO ARS=AR AUD=AU,KI,NR,TV AZN=AZ BAM=BA BBD=BB BDT=BD BHD=BH BIF=BI BND=BN BOB=BO BRL=BR BSD=BS BTN=BT BWP=BW BYN=BY
        BZD=BZ CAD=CA CDF=CD CHF=CH,LI CLP=CL CNY=CN COP=CO CRC=CR CUP=CU CVE=CV CZK=CZ DJF=DJ DKK=DK DOP=DO DZD=DZ EGP=EG ERN=ER ETB=ET
        EUR=AD,AT,BE,BG,CY,DE,EE,ES,FI,FR,GR,HR,IE,IT,LT,LU,LV,MC,ME,MT,NL,PT,SI,SK,SM,VA,XK FJD=FJ GBP=GB GEL=GE GHS=GH GMD=GM GNF=GN GTQ=GT GYD=GY HKD=HK
        HNL=HN HTG=HT HUF=HU IDR=ID ILS=IL,PS INR=IN IQD=IQ IRR=IR ISK=IS JMD=JM JOD=JO JPY=JP KES=KE KGS=KG KHR=KH KMF=KM KRW=KR KWD=KW KZT=KZ LAK=LA LBP=LB
        LKR=LK LRD=LR LSL=LS LYD=LY MAD=MA MDL=MD MGA=MG MKD=MK MMK=MM MNT=MN MOP=MO MRU=MR MUR=MU MVR=MV MWK=MW MXN=MX MYR=MY MZN=MZ NAD=NA NGN=NG NIO=NI
        NOK=NO NPR=NP NZD=NZ OMR=OM PAB=PA PEN=PE PGK=PG PHP=PH PKR=PK PLN=PL PYG=PY QAR=QA RON=RO RSD=RS RUB=RU RWF=RW SBD=SB SCR=SC SDG=SD SEK=SE SGD=SG
        SLE=SL SOS=SO SRD=SR SSP=SS STN=ST SYP=SY SZL=SZ THB=TH TJS=TJ TMT=TM TND=TN TOP=TO TRY=TR TTD=TT TWD=TW TZS=TZ UAH=UA UGX=UG
        USD=EC,FM,MH,PW,SV,TL,US UYU=UY UZS=UZ VES=VE VND=VN VUV=VU WST=WS XAF=CF,CG,CM,GA,GQ,TD XCD=AG,DM,GD,KN,LC,VC XOF=BF,BJ,CI,GW,ML,NE,SN,TG YER=YE
        ZAR=ZA ZMW=ZM ZWG=ZW
    """.trim().split(Regex("\\s+")).flatMap { line -> val (currency, countries) = line.split("="); countries.split(",").map { it to currency } }.toMap()
    val currencies = currencyOf.values.toSet()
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
            rates.filterKeys { it in Corridors.currencies }.forEach { (code, micros) ->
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
        // A currency the provider stopped publishing is left out and does not block the others.
        val at = rows.values.maxOfOrNull { it.second }
        val rates = Corridors.currencyOf.filterValues { rows[it]?.second == at }.mapNotNull { (country, currency) -> rows[currency]?.let { RateDto(currency, country, it.first, Rules.currencyDigits(currency)) } }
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
