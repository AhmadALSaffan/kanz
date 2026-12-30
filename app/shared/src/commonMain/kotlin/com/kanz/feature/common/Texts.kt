package com.kanz.feature.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.resources.*
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.*
import org.jetbrains.compose.resources.*

// ---- Dates: "Today" and "Yesterday", then "24 Dec", with the year when it differs. 24 hour clock. ----

fun today(): LocalDate = Clock.System.now().localDate()
@Composable
fun shortDate(date: LocalDate, today: LocalDate = today()): String {
    val month = stringArrayResource(Res.array.months_short).getOrElse(date.month.ordinal) { "" }
    return "${date.day} $month" + if (date.year != today.year && abs(today.daysUntil(date)) > 180) " ${date.year}" else ""
}
@Composable
fun longDate(date: LocalDate) = "${date.day} ${stringArrayResource(Res.array.months_long).getOrElse(date.month.ordinal) { "" }} ${date.year}"
@Composable
fun dayLabel(date: LocalDate, today: LocalDate = today()) = when (date) {
    today -> stringResource(Res.string.today)
    today.minus(1, DateTimeUnit.DAY) -> stringResource(Res.string.yesterday)
    else -> shortDate(date, today)
}
fun clockTime(at: Instant): String = at.toLocalDateTime(TimeZone.currentSystemDefault()).let { "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}" }
@Composable
fun dateTime(at: Instant) = stringResource(Res.string.date_time, dayLabel(at.localDate()), clockTime(at))
/** "2026-12" → "December". */
@Composable
fun monthName(month: String) = stringArrayResource(Res.array.months_long).getOrElse((month.substringAfter('-').toIntOrNull() ?: 1) - 1) { "" }
@Composable
fun monthShort(month: String) = stringArrayResource(Res.array.months_short).getOrElse((month.substringAfter('-').toIntOrNull() ?: 1) - 1) { "" }

@Composable
fun dueText(due: LocalDate, today: LocalDate = today()) = when (duePhase(due, today)) {
    DuePhase.Overdue -> stringResource(Res.string.overdue, shortDate(due, today))
    DuePhase.Today -> stringResource(Res.string.due_today)
    DuePhase.Tomorrow -> stringResource(Res.string.due_tomorrow)
    DuePhase.Later -> stringResource(Res.string.due, shortDate(due, today))
}

// ---- Names ----

val Category.text get() = when (this) {
    Category.INCOME -> Res.string.cat_income; Category.TRANSFER -> Res.string.cat_transfer; Category.SAVING -> Res.string.cat_saving; Category.GROCERIES -> Res.string.cat_groceries
    Category.BILLS -> Res.string.cat_bills; Category.EATING_OUT -> Res.string.cat_eating_out; Category.TRANSPORT -> Res.string.cat_transport; Category.SHOPPING -> Res.string.cat_shopping
    Category.GOVERNMENT -> Res.string.cat_government; Category.EDUCATION -> Res.string.cat_education; Category.RENT -> Res.string.cat_rent; Category.DONATION -> Res.string.cat_donation
    Category.TOP_UP -> Res.string.cat_top_up; Category.OTHER -> Res.string.cat_other
}
val Category.icon get() = when (this) {
    Category.INCOME -> KanzIcon.Cash; Category.TRANSFER -> KanzIcon.Send; Category.SAVING -> KanzIcon.Lock; Category.GROCERIES -> KanzIcon.Groceries; Category.BILLS -> KanzIcon.Bill
    Category.EATING_OUT -> KanzIcon.Cafe; Category.TRANSPORT -> KanzIcon.Fuel; Category.SHOPPING -> KanzIcon.Shopping; Category.GOVERNMENT -> KanzIcon.Government
    Category.EDUCATION -> KanzIcon.Education; Category.RENT -> KanzIcon.Key; Category.DONATION -> KanzIcon.Donate; Category.TOP_UP -> KanzIcon.Phone; Category.OTHER -> KanzIcon.More
}
val Category.tone get() = when (this) { Category.EATING_OUT, Category.SHOPPING, Category.RENT, Category.DONATION -> Tone.Peach; Category.TRANSPORT, Category.TOP_UP, Category.SAVING -> Tone.Saffron; else -> Tone.Mint }

val BillerKind.text get() = when (this) {
    BillerKind.ELECTRICITY -> Res.string.kind_electricity; BillerKind.WATER -> Res.string.kind_water; BillerKind.INTERNET -> Res.string.kind_internet; BillerKind.MOBILE -> Res.string.kind_mobile
    BillerKind.EDUCATION -> Res.string.kind_education; BillerKind.RENT -> Res.string.kind_rent; BillerKind.DONATION -> Res.string.kind_donation; BillerKind.OTHER -> Res.string.kind_other
}
val BillerKind.icon get() = when (this) {
    BillerKind.ELECTRICITY -> KanzIcon.Electricity; BillerKind.WATER -> KanzIcon.Water; BillerKind.INTERNET -> KanzIcon.Wifi; BillerKind.MOBILE -> KanzIcon.Phone
    BillerKind.EDUCATION -> KanzIcon.Education; BillerKind.RENT -> KanzIcon.Key; BillerKind.DONATION -> KanzIcon.Donate; BillerKind.OTHER -> KanzIcon.Bill
}
val BillerKind.tone get() = when (this) { BillerKind.ELECTRICITY, BillerKind.MOBILE -> Tone.Saffron; BillerKind.WATER -> Tone.Mint; BillerKind.EDUCATION -> Tone.Mist; else -> Tone.Peach }

val DocumentKind.text get() = when (this) {
    DocumentKind.PASSPORT -> Res.string.doc_passport; DocumentKind.NATIONAL_ID -> Res.string.doc_national_id; DocumentKind.VISA -> Res.string.doc_visa; DocumentKind.DRIVING_LICENCE -> Res.string.doc_licence
    DocumentKind.VEHICLE_REGISTRATION -> Res.string.doc_vehicle; DocumentKind.MUNICIPALITY -> Res.string.doc_municipality; DocumentKind.COURT -> Res.string.doc_court
}
val DocumentKind.about get() = when (this) {
    DocumentKind.PASSPORT -> Res.string.doc_passport_text; DocumentKind.NATIONAL_ID -> Res.string.doc_national_id_text; DocumentKind.VISA -> Res.string.doc_visa_text; DocumentKind.DRIVING_LICENCE -> Res.string.doc_licence_text
    DocumentKind.VEHICLE_REGISTRATION -> Res.string.doc_vehicle_text; DocumentKind.MUNICIPALITY -> Res.string.doc_municipality_text; DocumentKind.COURT -> Res.string.doc_court_text
}
val DocumentKind.icon get() = when (this) {
    DocumentKind.PASSPORT -> KanzIcon.Passport; DocumentKind.NATIONAL_ID -> KanzIcon.IdCard; DocumentKind.VISA -> KanzIcon.Plane; DocumentKind.DRIVING_LICENCE -> KanzIcon.Profile
    DocumentKind.VEHICLE_REGISTRATION -> KanzIcon.Car; DocumentKind.MUNICIPALITY -> KanzIcon.Home; DocumentKind.COURT -> KanzIcon.Shield
}
val FineKind.text get() = when (this) { FineKind.SPEEDING -> Res.string.fine_speeding; FineKind.PARKING -> Res.string.fine_parking; FineKind.LANE_CHANGE -> Res.string.fine_lane; FineKind.RED_LIGHT -> Res.string.fine_red_light; FineKind.OTHER -> Res.string.fine_other }
val PurchaseChannel.text get() = when (this) { PurchaseChannel.ONLINE -> Res.string.use_online; PurchaseChannel.CONTACTLESS -> Res.string.use_contactless; PurchaseChannel.ABROAD -> Res.string.use_abroad; PurchaseChannel.CASH_MACHINE -> Res.string.use_cash }
val FamilyRole.text get() = when (this) { FamilyRole.OWNER -> Res.string.role_owner; FamilyRole.FULL -> Res.string.role_full; FamilyRole.VIEW -> Res.string.role_view }
val RequestStatus.text get() = when (this) { RequestStatus.PENDING -> Res.string.request_waiting; RequestStatus.PAID -> Res.string.request_paid; RequestStatus.DECLINED -> Res.string.request_declined; RequestStatus.CANCELLED -> Res.string.request_cancelled }

@Composable
fun countryName(code: String) = Res.allStringResources["country_${code.lowercase()}"]?.let { stringResource(it) } ?: code
@Composable
fun accountName(account: AccountDto) = account.name.ifEmpty { stringResource(if (account.kind == AccountKind.FAMILY) Res.string.family_account else Res.string.main_account) }
@Composable
fun cardName(card: CardDto) = card.name.ifEmpty { stringResource(Res.string.card_main) }
fun firstName(name: String) = name.trim().substringBefore(' ')

/** "13,100.00 EGP". The server counts every currency in hundredths. */
fun foreignAmount(hundredths: Long, currency: String) = KanzMoney.ltr(foreignNumber(hundredths, currency) + KanzMoney.NBSP + currency)
fun foreignNumber(hundredths: Long, currency: String): String {
    val whole = (hundredths / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    return if (currency == "JPY" || currency == "KRW") whole else "$whole.${(hundredths % 100).toString().padStart(2, '0')}"
}

@Composable
fun transactionTitle(t: TransactionDto): String = when (t.kind) {
    TxKind.ADD_MONEY -> t.title.ifEmpty { stringResource(Res.string.tx_added) }
    TxKind.GOAL_IN -> stringResource(Res.string.tx_goal_in, t.title)
    TxKind.GOAL_OUT -> stringResource(Res.string.tx_goal_out, t.title)
    TxKind.DOCUMENT -> DocumentKind.entries.find { it.name == t.detail }?.let { stringResource(it.text) } ?: t.title
    TxKind.FINE -> FineKind.entries.find { it.name == t.detail }?.let { stringResource(it.text) } ?: t.title
    else -> t.title
}

// ---- Problems ----

/** [payment] adds that no money left the account, because that is what the person worries about. */
@Composable
fun problemText(problem: Problem?, payment: Boolean = false): String? = when (problem) {
    null -> null
    Problem.PhoneOffline -> stringResource(Res.string.phone_offline)
    Problem.ServerOff -> stringResource(Res.string.server_off)
    Problem.Unclear -> stringResource(Res.string.err_payment_unknown)
    Problem.Unknown -> stringResource(if (payment) Res.string.err_payment else Res.string.err_general)
    is Problem.Refused -> refusal(problem.error, payment)
}

@Composable
private fun refusal(e: ApiError, payment: Boolean): String {
    fun amount(key: String) = KanzMoney.format(Money(e.details[key]?.toLongOrNull() ?: 0))
    return when (e.code) {
        ErrorCode.BAD_CREDENTIALS -> stringResource(Res.string.err_credentials)
        ErrorCode.EMAIL_NOT_VERIFIED -> stringResource(Res.string.err_not_verified)
        ErrorCode.SIGN_UP_CLOSED -> stringResource(Res.string.sign_up_closed)
        ErrorCode.CODE_WRONG -> stringResource(Res.string.err_code_wrong)
        ErrorCode.CODE_EXPIRED -> stringResource(Res.string.err_code_expired)
        ErrorCode.CODE_TOO_MANY_TRIES -> stringResource(Res.string.err_code_tries)
        ErrorCode.EMAIL_NOT_SENT -> stringResource(Res.string.err_email)
        ErrorCode.PASSWORD_WEAK -> stringResource(Res.string.err_password_weak)
        ErrorCode.DEMO_NOT_ALLOWED -> stringResource(Res.string.err_demo)
        ErrorCode.PIN_WRONG -> stringResource(Res.string.err_pin_wrong, e.details["left"] ?: "0")
        ErrorCode.PIN_LOCKED -> stringResource(Res.string.pin_wait, waitText(e.details["retryAfter"]?.toLongOrNull() ?: 60))
        ErrorCode.PIN_WEAK -> stringResource(Res.string.pin_weak)
        ErrorCode.BIOMETRIC_REJECTED -> stringResource(Res.string.biometric_off)
        ErrorCode.INSUFFICIENT_FUNDS -> stringResource(Res.string.err_funds, amount("available"))
        ErrorCode.SAME_ACCOUNT -> stringResource(Res.string.err_same)
        ErrorCode.AMOUNT_INVALID -> stringResource(Res.string.err_amount)
        ErrorCode.ALREADY_PAID -> stringResource(Res.string.err_paid)
        ErrorCode.CARD_FROZEN -> stringResource(Res.string.err_card_frozen)
        ErrorCode.CARD_LOST -> stringResource(Res.string.err_card_lost)
        ErrorCode.CARD_LIMIT_DAILY -> stringResource(Res.string.err_card_daily, amount("limit"))
        ErrorCode.CARD_LIMIT_CASH -> stringResource(Res.string.err_card_cash, amount("limit"))
        ErrorCode.CARD_LIMIT_MONTHLY -> stringResource(Res.string.err_card_monthly, amount("limit"))
        ErrorCode.CARD_USE_OFF -> stringResource(Res.string.err_card_use)
        ErrorCode.RATE_TOO_OLD, ErrorCode.RATE_MISSING -> stringResource(Res.string.err_rate_old)
        ErrorCode.USER_NOT_FOUND -> stringResource(Res.string.err_user)
        ErrorCode.FAMILY_EXISTS -> stringResource(Res.string.err_family)
        ErrorCode.READ_ONLY -> stringResource(Res.string.err_read_only)
        ErrorCode.GOAL_NOT_EMPTY -> stringResource(Res.string.err_goal)
        ErrorCode.RATE_LIMITED -> stringResource(Res.string.err_too_many)
        ErrorCode.CONFLICT -> stringResource(if ("rateMicros" in e.details) Res.string.err_rate_changed else if (payment) Res.string.err_payment else Res.string.err_general)
        ErrorCode.FORBIDDEN -> stringResource(Res.string.err_forbidden)
        else -> stringResource(if (payment) Res.string.err_payment else Res.string.err_general)
    }
}
fun waitText(seconds: Long) = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
