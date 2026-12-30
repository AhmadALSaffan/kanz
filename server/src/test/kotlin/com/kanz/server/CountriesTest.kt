package com.kanz.server

import java.io.File
import kotlin.test.*

class CountriesTest {
    @Test fun everyCountryHasACurrencyAFlagAndANameInBothLanguages() {
        assertEquals(197, Corridors.currencyOf.size); assertFalse("SA" in Corridors.currencyOf)
        val resources = File("../app/shared/src/commonMain/composeResources")
        val names = listOf("values", "values-ar").map { File(resources, "$it/strings.xml").readText() }
        Corridors.currencyOf.forEach { (country, currency) ->
            val code = country.lowercase()
            assertEquals(3, currency.length, country); assertTrue(File(resources, "drawable/flag_$code.png").exists(), country)
            names.forEach { assertTrue("\"country_$code\"" in it, country) }
        }
    }
}
