package dev.lciszewski27.whereismymoney

import dev.lciszewski27.whereismymoney.domain.model.CurrencyInfo
import dev.lciszewski27.whereismymoney.domain.util.MoneyFormatter
import dev.lciszewski27.whereismymoney.domain.util.MoneyInput
import dev.lciszewski27.whereismymoney.domain.usecase.CurrencyConversionUseCase
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The `minorPerMajor` field was declared but unused: every formatter divided
 * by 100, so a JPY debt of 1000 rendered as "1000.00¥". These tests pin the
 * scale-aware behaviour of the single formatter and of conversion.
 */
class MoneyFormatterTest {

    @Test
    fun twoDecimalCurrency_keepsTwoDigits() {
        assertEquals("12.50", MoneyFormatter.format(1250L, "PLN"))
        assertEquals("0.05", MoneyFormatter.format(5L, "USD"))
        assertEquals("100.00", MoneyFormatter.format(10000L, "EUR"))
    }

    @Test
    fun zeroDecimalCurrency_hasNoFraction() {
        // 1000 yen is 1000 minor units, not 10.00.
        assertEquals("1000", MoneyFormatter.format(1000L, "JPY"))
        assertEquals("5000", MoneyFormatter.format(5000L, "HUF"))
        assertEquals("0", MoneyFormatter.format(0L, "JPY"))
    }

    @Test
    fun negativeAndForceSign() {
        assertEquals("-12.50", MoneyFormatter.format(-1250L, "PLN"))
        assertEquals("-1000", MoneyFormatter.format(-1000L, "JPY"))
        assertEquals("+12.50", MoneyFormatter.format(1250L, "PLN", forceSign = true))
        assertEquals("12.50", MoneyFormatter.format(1250L, "PLN", forceSign = false))
    }

    @Test
    fun withSymbol_appendsCurrencySymbol() {
        assertEquals("12.50zł", MoneyFormatter.formatWithSymbol(1250L, "PLN"))
        assertEquals("1000¥", MoneyFormatter.formatWithSymbol(1000L, "JPY"))
    }

    @Test
    fun unknownCurrency_defaultsToTwoDecimals() {
        assertEquals(100L, MoneyFormatter.minorPerMajorOf("XYZ"))
        assertEquals("12.34", MoneyFormatter.format(1234L, "XYZ"))
    }

    @Test
    fun decimalsFor_derivesFromScale() {
        assertEquals(2, MoneyFormatter.decimalsFor(100))
        assertEquals(3, MoneyFormatter.decimalsFor(1000))
        assertEquals(0, MoneyFormatter.decimalsFor(1))
    }

    @Test
    fun parse_zeroDecimalCurrency_countsWholeUnits() {
        // Typing "1000" into a JPY field must mean 1000 yen, not 100000.
        assertEquals(1000L, MoneyInput.parseInputToCents("1000", "JPY"))
        // A fractional part is not meaningful and is ignored.
        assertEquals(1000L, MoneyInput.parseInputToCents("1000.99", "JPY"))
        // The same digits in a /100 currency still scale by 100.
        assertEquals(100000L, MoneyInput.parseInputToCents("1000", "PLN"))
    }

    @Test
    fun parseAndFormat_roundTripPerCurrency() {
        for (currency in listOf("PLN", "USD", "JPY", "HUF")) {
            for (minor in listOf(0L, 1L, 99L, 100L, 1234L, 100000L)) {
                val text = MoneyFormatter.format(minor, currency)
                assertEquals(
                    "$currency $minor round-tripped to $text",
                    minor,
                    MoneyInput.parseInputToCents(text, currency)
                )
            }
        }
    }

    @Test
    fun convertAccountsForDifferentMinorUnitScales() {
        val engine = CurrencyConversionUseCase()
        // 0.025 PLN per yen: 1000 JPY should be 25 PLN = 2500 cents.
        engine.setRate("JPY", "PLN", 0.025)
        assertEquals(2500L, engine.convert(1000L, "JPY", "PLN"))

        // Reverse direction: 2500 PLN cents -> 1000 yen minor units.
        assertEquals(1000L, engine.convert(2500L, "PLN", "JPY"))
    }

    @Test
    fun convertSameCurrencyIsIdentityEvenForZeroDecimal() {
        val engine = CurrencyConversionUseCase()
        assertEquals(1000L, engine.convert(1000L, "JPY", "JPY"))
    }

    @Test
    fun formatAmount_followsCurrencyScale() {
        val engine = CurrencyConversionUseCase()
        assertEquals("1000 ¥", engine.formatAmount(1000L, "JPY"))
        assertEquals("12.50 zł", engine.formatAmount(1250L, "PLN", includeCode = false))
        assertEquals("12.50 PLN", engine.formatAmount(1250L, "PLN", includeCode = true))
    }

    @Test
    fun allDeclaredCurrenciesHaveUsableScale() {
        for (info in CurrencyInfo.AVAILABLE) {
            // A declared 0 (or negative) scale would silently mean /100.
            assertEquals(
                "${info.code} must declare a positive minorPerMajor",
                true,
                info.minorPerMajor > 0
            )
        }
    }
}