package dev.lciszewski27.whereismymoney.domain.model

import dev.lciszewski27.whereismymoney.domain.util.MoneyFormatter

/**
 * Domain model for a single debt/IOU transaction.
 * Amount is stored in minor units (cents) for the given [currency].
 */
data class Debt(
    val id: String,
    val personId: String,
    val amountCents: Long,
    val currency: String,
    val type: DebtType,
    val description: String,
    val timestamp: Long,
    val dueDateMillis: Long?,
    val isSettled: Boolean,
    val categoryId: String? = null,
    /** Payment that spawned this remaining-balance debt, if any (see repository reversal logic). */
    val originPaymentId: String? = null
) {
    /**
     * Human-readable major-unit amount (e.g. "12.50" for 1250 cents of a
     * two-decimal currency). Scales by the currency's own minor-unit count,
     * so a JPY debt of 1000 does not become 10.0.
     */
    val majorAmount: Double
        get() = amountCents / MoneyFormatter.minorPerMajorOf(currency).toDouble()

    companion object {
        val EMPTY = Debt(
            id = "", personId = "", amountCents = 0L, currency = "PLN",
            type = DebtType.THEY_OWE_ME, description = "",
            timestamp = 0L, dueDateMillis = null, isSettled = false
        )
    }
}