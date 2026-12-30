package com.kanz.domain

import com.kanz.core.*
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.datetime.*

/**
 * One key per payment. Trying the same payment again keeps the key, so it can never be paid twice.
 * Changing anything about the payment, or finishing it, makes a new key.
 */
class PaymentKey {
    private var content: List<Any?>? = null
    private var key = ""
    @OptIn(ExperimentalUuidApi::class)
    fun of(vararg payment: Any?): String {
        val next = payment.toList()
        if (next != content) { content = next; key = Uuid.random().toString() }
        return key
    }
    fun finished() { content = null }
}

/** Typing an amount on the keypad: at most 7 digits and two decimals. */
object AmountInput {
    fun add(text: String, key: Char): String = when {
        key == '.' -> if ('.' in text) text else text.ifEmpty { "0" } + "."
        '.' in text -> if (text.substringAfter('.').length < 2) text + key else text
        text == "0" -> key.toString()
        text.length < 7 -> text + key
        else -> text
    }
    fun remove(text: String) = text.dropLast(1)
    fun money(text: String): Money = Money.parse(text) ?: Money.ZERO
    fun of(money: Money) = if (money.halalas % 100 == 0L) "${money.halalas / 100}" else "${money.halalas / 100}.${(money.halalas % 100).toString().padStart(2, '0')}"
    /** "1250.5" → "1,250.5", keeping what was typed. */
    fun display(text: String): String {
        val whole = text.substringBefore('.').ifEmpty { "0" }.reversed().chunked(3).joinToString(",").reversed()
        return if ('.' in text) "$whole.${text.substringAfter('.')}" else whole
    }
}

enum class DuePhase { Overdue, Today, Tomorrow, Later }
fun duePhase(due: LocalDate, today: LocalDate) = when {
    due < today -> DuePhase.Overdue
    due == today -> DuePhase.Today
    due == today.plus(1, DateTimeUnit.DAY) -> DuePhase.Tomorrow
    else -> DuePhase.Later
}

/** The yellow tip: only when this bill really is lower than the last paid one. */
fun billLowerThanLast(biller: BillerDto): Boolean {
    val now = biller.current?.takeIf { it.paidAt == null } ?: return false
    val last = biller.history.filter { it.paidAt != null && it.id != now.id }.maxByOrNull { it.dueDate } ?: return false
    return now.amount < last.amount
}

/** Documents that expire within 60 days, soonest first, including the ones already expired. */
fun needsAttention(documents: List<DocumentDto>, today: LocalDate) = documents.filter { today.daysUntil(it.expiry) <= 60 }.sortedBy { it.expiry }

/** What to put aside each month: rounded up to a whole halala, so the target is reached in time. */
fun monthlySaving(target: Money, months: Int) = Money((target.halalas + months - 1) / months)

fun Instant.localDate(zone: TimeZone = TimeZone.currentSystemDefault()) = toLocalDateTime(zone).date

/** The goals closest to done come first; finished ones last. */
fun goalsForHome(goals: List<GoalDto>) = goals.sortedWith(compareBy({ it.saved >= it.target }, { -it.saved.percentOf(it.target) })).take(2)

/** When to remind on the phone: at 10:00 the day before a bill is due. */
data class Reminder(val id: String, val name: String, val amount: Money, val due: LocalDate, val at: Instant)
fun reminders(billers: List<BillerDto>, now: Instant, zone: TimeZone = TimeZone.currentSystemDefault()): List<Reminder> = billers.mapNotNull { b ->
    val bill = b.current?.takeIf { it.paidAt == null } ?: return@mapNotNull null
    val at = bill.dueDate.minus(1, DateTimeUnit.DAY).atTime(10, 0).toInstant(zone)
    if (at > now) Reminder(bill.id, b.name, bill.amount, bill.dueDate, at) else null
}.sortedBy { it.at }.take(40)
