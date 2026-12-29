package com.kanz.core

import kotlin.jvm.JvmInline
import kotlinx.serialization.Serializable

/** Riyal amount in whole halalas. 100 halalas = 1 riyal. Never use Double or Float for money. */
@Serializable
@JvmInline
value class Money(val halalas: Long) : Comparable<Money> {
    operator fun plus(other: Money) = Money(addExact(halalas, other.halalas))
    operator fun minus(other: Money) = Money(addExact(halalas, negateExact(other.halalas)))
    operator fun unaryMinus() = Money(negateExact(halalas))
    override fun compareTo(other: Money) = halalas.compareTo(other.halalas)

    val isPositive get() = halalas > 0
    val isZero get() = halalas == 0L

    /** Splits into [people] shares. The first share takes the leftover halalas, so the sum is always exact. */
    fun split(people: Int): List<Money> {
        require(people > 0) { "people must be positive" }
        val share = halalas / people
        val leftover = halalas - share * people
        return List(people) { Money(if (it == 0) share + leftover else share) }
    }

    /** Whole percent of [total], rounded down. 0 when [total] is zero. */
    fun percentOf(total: Money): Int =
        if (total.halalas <= 0) 0 else (halalas.coerceAtLeast(0) * 100 / total.halalas).toInt()

    companion object {
        val ZERO = Money(0)
        /** The highest amount one operation may move: 1,000,000 riyals. */
        val MAX_OPERATION = riyals(1_000_000)
        fun riyals(riyals: Long) = Money(riyals * 100)

        /** Reads typed text such as "350", "12.5" or "1,250.00". Null when it is not a valid amount. */
        fun parse(text: String): Money? {
            val clean = text.replace(",", "").trim()
            if (!Regex("""\d{1,10}(\.\d{0,2})?""").matches(clean)) return null
            val riyals = clean.substringBefore('.').toLong()
            val halalas = clean.substringAfter('.', "").padEnd(2, '0').toLong()
            return Money(riyals * 100 + halalas)
        }
    }
}

private fun addExact(a: Long, b: Long): Long {
    val r = a + b
    if (((a xor r) and (b xor r)) < 0) throw ArithmeticException("Money overflow")
    return r
}

private fun negateExact(a: Long): Long {
    if (a == Long.MIN_VALUE) throw ArithmeticException("Money overflow")
    return -a
}

fun Iterable<Money>.sum(): Money = fold(Money.ZERO) { total, next -> total + next }
