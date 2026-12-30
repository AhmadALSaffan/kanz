package com.kanz

import com.kanz.navigation.Visits
import kotlin.test.*

class VisitsTest {
    @Test fun nobodyGetsTheScreensOfTheLastPerson() {
        val visits = Visits(); val first = visits.of("a")
        assertSame(first, visits.of("a"))
        val out = visits.of(null); assertNotSame(first, out)
        assertNotSame(first, visits.of("a")); assertNotSame(out, visits.of(null))
    }
}
