package dev.lciszewski27.whereismymoney.domain.util

import dev.lciszewski27.whereismymoney.domain.model.CurrencyInfo

/**
 * Single source of truth for turning stored minor units into display text.
 *
 * Amounts are stored as [Long] in the currency's minor unit. Most currencies
 * use 100 minor units per major, but not all do: JPY and HUF have none
 * ([CurrencyInfo.minorPerMajor] == 1) and a few use 1000. Every display site
 * used to hardcode /100, which rendered ¥1000 as "1000.00¥" and invented a
 * fractional part that does not exist.
 *
 * Pure Kotlin (no Android deps) so it is unit-testable and usable from
 * domain, UI and previews alike.
 */
object MoneyFormatter {

    /**
     * Format [minorUnits] of [currency] for display, without a symbol.
     * 1250 in PLN -> "12.50"; 1000 in JPY -> "1000".
     *
     * [forceSign] prepends "+" for non-negative values (used where the sign
     * itself carries meaning, e.g. "they owe me" rows).
     */
    fun format(
        minorUnits: Long,
        currency: String,
        forceSign: Boolean = false
    ): String {
        val scale = minorPerMajorOf(currency)
        val negative = minorUnits < 0
        val abs = if (minorUnits == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(minorUnits)
        val major = abs / scale
        val minor = abs % scale

        val body = if (scale == 1L) {
            // Currencies without a fractional unit (JPY, HUF): no decimal point.
            "$major"
        } else {
            val digits = decimalsFor(scale)
            "$major.${minor.toString().padStart(digits, '0')}"
        }
        val sign = when {
            negative -> "-"
            forceSign -> "+"
            else -> ""
        }
        return sign + body
    }

    /** Convenience: [format] with the currency symbol appended. */
    fun formatWithSymbol(
        minorUnits: Long,
        currency: String,
        forceSign: Boolean = false
    ): String {
        val info = CurrencyInfo.fromCode(currency)
        return "${format(minorUnits, currency, forceSign)}${info.symbol}"
    }

    /** Minor units per major for [currency]; defaults to 100 for unknowns. */
    fun minorPerMajorOf(currency: String): Long {
        val scale = CurrencyInfo.fromCode(currency).minorPerMajor
        return if (scale > 0) scale.toLong() else 100L
    }

    /** Decimal digits implied by a scale of [minorPerMajor] (100 -> 2, 1 -> 0). */
    fun decimalsFor(minorPerMajor: Long): Int {
        var digits = 0
        var scale = minorPerMajor
        while (scale > 1) {
            scale /= 10
            digits++
        }
        return digits
    }
}