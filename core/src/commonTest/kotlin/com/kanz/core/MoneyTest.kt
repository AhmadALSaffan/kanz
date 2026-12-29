package com.kanz.core

import kotlin.test.*

class MoneyTest {
    @Test fun splitKeepsEveryHalala() {
        val shares = Money.riyals(100).split(3)
        assertEquals(listOf(Money(3334), Money(3333), Money(3333)), shares)
        assertEquals(Money.riyals(100), shares.sum())
    }
    @Test fun parsesTypedAmounts() {
        assertEquals(Money(35000), Money.parse("350"))
        assertEquals(Money(1250), Money.parse("12.5"))
        assertEquals(Money(125000), Money.parse("1,250.00"))
        assertNull(Money.parse("1.234")); assertNull(Money.parse("-5")); assertNull(Money.parse("")); assertNull(Money.parse("1e5"))
    }
    @Test fun overflowFailsInsteadOfWrapping() { assertFailsWith<ArithmeticException> { Money(Long.MAX_VALUE) + Money(1) } }
    @Test fun percentAtExactLimit() {
        assertEquals(100, Money(40000).percentOf(Money(40000)))
        assertEquals(99, Money(39999).percentOf(Money(40000)))
        assertEquals(0, Money(1).percentOf(Money.ZERO))
    }
    @Test fun convertsWithoutFloats() {
        assertEquals(1_310_000, Rules.convert(Money.riyals(1000), 13_100_000))
        assertEquals(13, Rules.convert(Money(1), 13_100_000))
    }
    @Test fun qrRoundTrip() {
        assertEquals("KZ7F3K9M2P", Rules.kanzIdFromQr(Rules.qrText("KZ7F3K9M2P")))
        assertNull(Rules.kanzIdFromQr("https://example.com"))
    }
    @Test fun lostCardIsFinal() {
        assertFalse(CardStatus.LOST.canBecome(CardStatus.ACTIVE)); assertTrue(CardStatus.FROZEN.canBecome(CardStatus.ACTIVE))
    }
}
