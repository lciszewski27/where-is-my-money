package dev.lciszewski27.whereismymoney.domain.model

import dev.lciszewski27.whereismymoney.domain.util.MoneyFormatter

/**
 * Aggregated dashboard summary computed from all unsettled debts.
 */
data class DashboardSummary(
    val totalReceivablesCents: Long = 0L,
    val totalPayablesCents: Long = 0L,
    val primaryCurrency: String = "PLN",
    /** Receivables converted to primary currency minus payables converted. */
    val netBalanceCents: Long = 0L,
    val totalActiveDebts: Int = 0,
    val activeCurrencies: Set<String> = emptySet(),
    /**
     * Active amounts (in each key currency's own minor units) that could NOT
     * be converted into [primaryCurrency] because no exchange rate exists.
     * They are excluded from the converted totals above — never treated as
     * 1:1 — and surfaced separately so the UI can show them per currency.
     */
    val unconvertedReceivablesCentsByCurrency: Map<String, Long> = emptyMap(),
    val unconvertedPayablesCentsByCurrency: Map<String, Long> = emptyMap()
) {
    /** True when some active debt is missing from the converted totals. */
    val hasUnconvertedAmounts: Boolean
        get() = unconvertedReceivablesCentsByCurrency.isNotEmpty() ||
            unconvertedPayablesCentsByCurrency.isNotEmpty()
    // Minor-unit -> major conversions are currency-dependent (see
    // MoneyFormatter); nothing should scale by a hardcoded 100. These were
    // unused leftovers that implied all currencies have two decimals.
    val netBalanceMajor: Double
        get() = netBalanceCents / MoneyFormatter.minorPerMajorOf(primaryCurrency).toDouble()
    val totalReceivablesMajor: Double
        get() = totalReceivablesCents / MoneyFormatter.minorPerMajorOf(primaryCurrency).toDouble()
    val totalPayablesMajor: Double
        get() = totalPayablesCents / MoneyFormatter.minorPerMajorOf(primaryCurrency).toDouble()
}