package com.kanz

import com.kanz.core.*
import com.kanz.designsystem.KanzMoney
import com.kanz.domain.*
import kotlin.test.*
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class RulesTest {
    private val today = LocalDate(2026, 12, 30)
    private fun type(keys: String) = keys.fold("", AmountInput::add)

    @Test fun keypadKeepsTwoDecimalsAndSevenDigits() {
        assertEquals("12.34", type("12.3456")); assertEquals("0.5", type(".5")); assertEquals("5", type("05")); assertEquals("1234567", type("12345678")); assertEquals("1.2", type("1..2"))
        assertEquals(Money(1234), AmountInput.money("12.34")); assertEquals(Money(50), AmountInput.money("0.5")); assertEquals(Money.ZERO, AmountInput.money(""))
        assertEquals("1,250.5", AmountInput.display("1250.5")); assertEquals("0", AmountInput.display("")); assertEquals("416.07", AmountInput.of(Money(41607)))
    }

    @Test fun samePaymentKeepsItsKeyUntilItChangesOrFinishes() {
        val key = PaymentKey(); val first = key.of("a", 100L)
        assertEquals(first, key.of("a", 100L))
        val second = key.of("a", 200L); assertNotEquals(first, second)
        key.finished(); assertNotEquals(second, key.of("a", 200L))
    }

    @Test fun moneyIsWrittenWithLatinDigits() {
        assertEquals("24,860.50", KanzMoney.number(Money(2_486_050))); assertEquals("5,000", KanzMoney.short(Money(500_000))); assertEquals("0.05", KanzMoney.number(Money(5)))
    }

    @Test fun duePhases() {
        assertEquals(listOf(DuePhase.Overdue, DuePhase.Today, DuePhase.Tomorrow, DuePhase.Later), listOf(29, 30, 31).map { duePhase(LocalDate(2026, 12, it), today) } + duePhase(LocalDate(2027, 1, 1), today))
    }

    @Test fun monthlySavingReachesTheTarget() { for (months in 1..60) { val m = monthlySaving(Money(500_000), months); assertTrue(m.halalas * months >= 500_000); assertTrue((m.halalas - 1) * months < 500_000) } }

    private fun biller(now: BillDto?, vararg past: BillDto) = BillerDto("b", "Power", BillerKind.ELECTRICITY, null, false, true, now, past.toList())
    private fun bill(id: String, amount: Long, due: LocalDate, paid: Boolean) = BillDto(id, Money(amount), due, null, if (paid) Instant.parse("2026-11-01T00:00:00Z") else null)

    @Test fun theTipOnlyShowsWhenTheBillIsLower() {
        val last = bill("1", 300, LocalDate(2026, 11, 30), true)
        assertTrue(billLowerThanLast(biller(bill("2", 200, today, false), last)))
        assertFalse(billLowerThanLast(biller(bill("2", 300, today, false), last)))
        assertFalse(billLowerThanLast(biller(bill("2", 200, today, false)))); assertFalse(billLowerThanLast(biller(null, last)))
    }

    @Test fun remindersComeTheDayBeforeAndSkipPaidBills() {
        val now = Instant.parse("2026-12-30T09:00:00Z")
        val planned = reminders(listOf(biller(bill("a", 100, LocalDate(2027, 1, 5), false)), biller(bill("b", 100, LocalDate(2027, 1, 5), true)), biller(bill("c", 100, today, false))), now, TimeZone.UTC)
        assertEquals(listOf("a" to Instant.parse("2027-01-04T10:00:00Z")), planned.map { it.id to it.at })
    }

    @Test fun documentsThatExpireSoonComeFirst() {
        fun doc(id: String, expiry: LocalDate) = DocumentDto(id, DocumentKind.PASSPORT, "P", expiry, Money(100), 5, null, null, null)
        assertEquals(listOf("old", "soon"), needsAttention(listOf(doc("later", LocalDate(2027, 6, 1)), doc("soon", LocalDate(2027, 2, 1)), doc("old", LocalDate(2026, 12, 1))), today).map { it.id })
    }
}
