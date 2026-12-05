package com.djnitehawk.kcalc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattingTest {
    @Test
    fun formatMoneyGroupsAndSigns() {
        assertEquals("$0.00", formatMoney(0))
        assertEquals("$0.05", formatMoney(5))
        assertEquals("$1,234.56", formatMoney(123_456))
        assertEquals("−$5.00", formatMoney(-500))
        assertEquals("$1,234,567,890.12", formatMoney(123_456_789_012))
    }

    @Test
    fun moneyInputAcceptsPartialAmountsUpToNineWholeDigits() {
        listOf("", "0", "12", "12.", ".5", "12.34", "123456789.99").forEach { assertTrue(it, isMoneyInput(it)) }
        listOf("1234567890", "12345678901", "1.234", "1,000", "-1", "1.2.3", "abc", " 1").forEach { assertFalse(it, isMoneyInput(it)) }
    }

    @Test
    fun parseMoneyReturnsCents() {
        assertEquals(1_200L, parseMoney("12"))
        assertEquals(1_200L, parseMoney("12."))
        assertEquals(1_230L, parseMoney("12.3"))
        assertEquals(1_234L, parseMoney("12.34"))
        assertEquals(50L, parseMoney(".5"))
        assertEquals(0L, parseMoney("0"))
        assertEquals(12_345_678_999L, parseMoney("123456789.99"))
        assertNull(parseMoney(""))
        assertNull(parseMoney("."))
    }

    @Test
    fun numberInputAllowsThousandsSeparators() {
        listOf("", "1", "1,234", "1,234.5", ".5", "12.").forEach { assertTrue(it, isNumberInput(it)) }
        listOf("1.2.3", "-1", "1a", "1 000").forEach { assertFalse(it, isNumberInput(it)) }
    }

    @Test
    fun parseNumberIgnoresSeparatorsAndFallsBackToZero() {
        assertEquals(1_234.5, parseNumber("1,234.5"), 0.0)
        assertEquals(12.0, parseNumber("12."), 0.0)
        assertEquals(0.0, parseNumber(""), 0.0)
        assertEquals(0.0, parseNumber("."), 0.0)
        assertEquals(0.0, parseNumber("9".repeat(400)), 0.0) // past Double range: would be Infinity
    }

    @Test
    fun usdRoundsToCents() {
        assertEquals("$3.00", usd(3.0))
        assertEquals("$1,234.57", usd(1_234.567))
        assertEquals("−$2.50", usd(-2.5))
    }

    @Test
    fun decimalFormatUsesUsSymbolsWithTheGivenFractionDigits() {
        assertEquals("1,234.5", decimalFormat(0, 2).format(1_234.5))
        assertEquals("1.00", decimalFormat(2, 2).format(1.0))
        assertEquals("1,235", decimalFormat(0, 0).format(1_234.6))
    }
}
