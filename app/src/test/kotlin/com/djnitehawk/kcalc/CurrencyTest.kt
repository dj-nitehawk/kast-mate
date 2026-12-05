package com.djnitehawk.kcalc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrencyTest {
    /** Currency names are persisted (calc prefs, each mode's last currency, expense rates), so they must not change. */
    @Test
    fun entryNamesAreStable() {
        assertEquals(
            listOf(
                "AED", "ARS", "AUD", "BDT", "BRL", "CAD", "CHF", "CLP", "CNY", "COP", "CZK", "DKK", "EGP", "EUR", "GBP",
                "HKD", "HUF", "IDR", "ILS", "INR", "ISK", "JPY", "KRW", "LKR", "MXN", "MYR", "NOK", "NZD", "PHP", "PKR",
                "PLN", "RON", "RUB", "SAR", "SEK", "SGD", "THB", "TRY", "TWD", "UAH", "VND", "ZAR",
            ),
            Currency.entries.map { it.name },
        )
    }

    @Test
    fun entriesAreConsistent() {
        Currency.entries.forEach { c ->
            assertTrue("$c range", c.min < c.max)
            assertTrue("$c example ${c.example}", c.example.toDouble() in c.min..c.max)
            assertEquals("$c chips", 5, c.chips.size)
            assertEquals("$c chips sorted", c.chips.sorted(), c.chips)
            assertTrue("$c default amount is a chip", c.defaultAmount in c.chips)
            assertTrue("$c decimals", c.decimals in 0..2 && c.effectiveRateDecimals in 0..4)
        }
    }

    @Test
    fun formatShowsCodeGroupingAndCurrencyDecimals() {
        assertEquals("LKR 100,000.00", Currency.LKR.format(100_000.0))
        assertEquals("-LKR 500.00", Currency.LKR.format(-500.0))
        assertEquals("JPY 1,235", Currency.JPY.format(1_234.6))
    }

    @Test
    fun formatRateKeepsUpToSixDecimals() {
        assertEquals("157.123457", Currency.JPY.formatRate(157.123456789))
        assertEquals("300.00", Currency.LKR.formatRate(300.0))
        assertEquals("0.921", Currency.EUR.formatRate(0.921))
    }

    @Test
    fun formatInputDropsTrailingZeros() {
        assertEquals("100,000", Currency.LKR.formatInput(100_000.0))
        assertEquals("12.5", Currency.LKR.formatInput(12.5))
        assertEquals("2", Currency.JPY.formatInput(1.5))
    }
}
