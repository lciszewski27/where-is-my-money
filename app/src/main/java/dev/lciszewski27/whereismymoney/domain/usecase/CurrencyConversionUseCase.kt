package dev.lciszewski27.whereismymoney.domain.usecase

import dev.lciszewski27.whereismymoney.domain.model.CurrencyInfo
import dev.lciszewski27.whereismymoney.domain.model.ExchangeRate
import dev.lciszewski27.whereismymoney.domain.util.MoneyFormatter
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToLong

/**
 * Pure computation engine for currency conversions.
 * All exchange rates are stored locally and managed by the user.
 * Falls back to 1:1 when no rate is configured.
 *
 * The rate table is immutable and swapped atomically: [convert] is called
 * from Room flow combinators on IO threads while [syncRates] rewrites the
 * table from the app-level collector. A plain [MutableList] would let a
 * reader observe the table mid-clear (transiently 1:1) or throw a
 * ConcurrentModificationException; a copy-on-write reference avoids both.
 */
class CurrencyConversionUseCase {

    private val rates = AtomicReference<List<ExchangeRate>>(emptyList())

    /**
     * Convert [cents] in [fromCurrency] to the equivalent cents in [toCurrency].
     * Fallback to 1:1 if no rate is found.
     *
     * Rates express major-unit value (1 USD = 4 PLN), so the minor-unit
     * counts are applied explicitly: 1000 JPY (scale 1) at rate 0.025 is
     * 25 major PLN, i.e. 2500 PLN cents. Skipping this made JPY/HUF amounts
     * 100x off after conversion.
     */
    fun convert(cents: Long, fromCurrency: String, toCurrency: String): Long {
        if (fromCurrency == toCurrency) return cents
        val rate = findRate(fromCurrency, toCurrency) ?: 1.0
        val fromScale = MoneyFormatter.minorPerMajorOf(fromCurrency).toDouble()
        val toScale = MoneyFormatter.minorPerMajorOf(toCurrency).toDouble()
        return (cents * rate * toScale / fromScale).roundToLong()
    }

    /**
     * Return the rate from [from] to [to]; null = fallback to 1:1.
     */
    fun findRate(from: String, to: String): Double? {
        val snapshot = rates.get()
        snapshot.firstOrNull { it.fromCurrency == from && it.toCurrency == to }?.let { return it.rate }
        snapshot.firstOrNull { it.fromCurrency == to && it.toCurrency == from }?.let {
            if (it.rate == 0.0) return null
            return 1.0 / it.rate
        }
        return null
    }

    fun setRate(from: String, to: String, rate: Double) {
        if (from == to) return
        if (!rate.isFinite() || rate <= 0.0) return
        rates.updateAndGet { current ->
            current.filterNot { it.fromCurrency == from && it.toCurrency == to } +
                ExchangeRate(from, to, rate)
        }
    }

    fun removeRate(from: String, to: String) {
        rates.updateAndGet { current ->
            current.filterNot { it.fromCurrency == from && it.toCurrency == to }
        }
    }

    fun getAllRates(): List<ExchangeRate> = rates.get()

    /**
     * Replace the in-memory rate table, e.g. with rates loaded from
     * persistent storage on app start. Invalid entries are skipped.
     */
    fun syncRates(persisted: List<ExchangeRate>) {
        // Build the new table off to the side in one shot, so readers never
        // see a partially cleared table.
        val valid = persisted
            .filter { it.fromCurrency != it.toCurrency }
            .filter { it.rate.isFinite() && it.rate > 0.0 }
            // Last entry per pair wins, matching the old remove-then-add.
            .associateBy { it.fromCurrency to it.toCurrency }
            .values
        rates.set(valid.toList())
    }

    /** Format amount with the proper currency symbol. */
    fun formatAmount(cents: Long, currency: String, includeCode: Boolean = false): String {
        val info = CurrencyInfo.fromCode(currency)
        // Delegate to MoneyFormatter so the decimal count follows the
        // currency (JPY has none) instead of a hardcoded %.2f.
        val formatted = MoneyFormatter.format(cents, currency)
        return if (includeCode) "$formatted ${info.code}" else "$formatted ${info.symbol}"
    }
}