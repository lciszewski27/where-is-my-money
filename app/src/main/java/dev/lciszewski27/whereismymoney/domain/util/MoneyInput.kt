package dev.lciszewski27.whereismymoney.domain.util

/**
 * Shared helpers for parsing/formatting monetary *input* fields.
 *
 * Amounts are stored as [Long] in minor units. The number of minor units per
 * major is currency-dependent ([MoneyFormatter.minorPerMajorOf]): most use
 * 100, but JPY/HUF use 1. Parsing therefore needs the currency, so typing
 * "1000" into a JPY field means 1000 yen, not 100000.
 *
 * Pure Kotlin so the add-debt sheet and the partial-payoff dialog share a
 * single implementation.
 */
object MoneyInput {

    /**
     * Parse user input like "12.50", "12,5" or ".99" to minor units for
     * [currency]. Returns 0 for unparseable input. Handles a leading minus
     * sign so that "-5.20" parses to -520 (not -480).
     *
     * For zero-decimal currencies (scale 1) any fractional part is ignored:
     * "1000.99" in JPY is 1000.
     */
    fun parseInputToCents(input: String, currency: String = "PLN"): Long {
        val scale = MoneyFormatter.minorPerMajorOf(currency)
        val decimals = MoneyFormatter.decimalsFor(scale)

        val normalized = input.trim().replace(',', '.')
        if (normalized.isEmpty()) return 0L
        val negative = normalized.startsWith("-")
        val unsigned = if (negative) normalized.drop(1) else normalized
        val parts = unsigned.split(".")

        // multiplyExact/addExact: a very long major can overflow Long once
        // scaled, which used to wrap to a negative amount. Overflow is
        // unparseable input, so treat it as 0 rather than a corrupt value.
        val total = when {
            parts.size == 1 -> parts[0].toLongOrNull()?.let { major ->
                runCatching { Math.multiplyExact(major, scale) }.getOrDefault(0L)
            } ?: 0L
            parts.size == 2 -> {
                val major = parts[0].toLongOrNull() ?: 0L
                val minor = if (decimals == 0) {
                    0L
                } else {
                    parts[1].take(decimals).padEnd(decimals, '0').toLongOrNull() ?: 0L
                }
                runCatching {
                    Math.addExact(Math.multiplyExact(major, scale), minor)
                }.getOrDefault(0L)
            }
            else -> 0L
        }
        return if (negative) -total else total
    }

    /**
     * Format minor units for an input field, e.g. 1250 in PLN -> "12.50".
     * Zero-decimal currencies format with no fractional part ("1000").
     */
    fun formatCentsForInput(cents: Long, currency: String = "PLN"): String =
        MoneyFormatter.format(cents, currency)
}