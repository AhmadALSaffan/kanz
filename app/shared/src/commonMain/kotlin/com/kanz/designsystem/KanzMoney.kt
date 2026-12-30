package com.kanz.designsystem

import com.kanz.core.Money

/**
 * One place for showing riyal amounts, always from whole halalas.
 * Example: "⃁ 1,250.00". The sign is on the left of the number in English and in Arabic.
 */
object KanzMoney {
    const val RIYAL = "\u20C1"
    const val NBSP = "\u00A0"
    private const val LRI = "\u2066" // left-to-right isolate, so Arabic sentences never reorder the amount
    private const val PDI = "\u2069"

    /** Without decimals, exact halves round to the even riyal, the same as java.text.DecimalFormat in the handoff. */
    fun number(money: Money, decimals: Boolean = true): String {
        val value = if (money.halalas < 0) 0UL - money.halalas.toULong() else money.halalas.toULong()
        var riyals = value / 100UL
        val rest = (value % 100UL).toInt()
        if (!decimals && (rest > 50 || rest == 50 && riyals % 2UL == 1UL)) riyals += 1UL
        val grouped = riyals.toString().reversed().chunked(3).joinToString(",").reversed()
        return if (decimals) "$grouped.${rest.toString().padStart(2, '0')}" else grouped
    }
    /** "1,250" or "1,250.50": decimals only when there are some. */
    fun short(money: Money) = number(money, decimals = money.halalas % 100 != 0L)

    fun ltr(text: String) = "$LRI$text$PDI"
    fun format(money: Money, decimals: Boolean = true) = ltr("$RIYAL$NBSP${number(money, decimals)}")
    /** List rows: money in shows "+ ⃁ 350.00", money out shows no sign. */
    fun signed(money: Money) = if (money.halalas > 0) ltr("+$NBSP$RIYAL$NBSP${number(money)}") else format(money)
}
