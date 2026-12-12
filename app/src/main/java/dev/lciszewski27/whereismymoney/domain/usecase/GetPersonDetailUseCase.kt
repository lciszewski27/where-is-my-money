package dev.lciszewski27.whereismymoney.domain.usecase

import dev.lciszewski27.whereismymoney.domain.model.Debt
import dev.lciszewski27.whereismymoney.domain.model.DebtType
import dev.lciszewski27.whereismymoney.domain.model.Payment
import dev.lciszewski27.whereismymoney.domain.model.Person
import dev.lciszewski27.whereismymoney.domain.repository.DebtRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Combined person info + their unsettled debts + computed net.
 *
 * [netCents] is converted into the primary currency using only debts that
 * have an exchange rate. Debts without a rate are excluded from the net
 * (never converted 1:1) and reported per currency in
 * [unconvertedNetCentsByCurrency] (signed: + they owe me, − I owe them,
 * in that currency's own minor units).
 */
data class PersonDetailData(
    val person: Person?,
    val debts: List<Debt>,
    val payments: List<Payment> = emptyList(),
    val netCents: Long = 0L,
    val netCurrency: String = "PLN",
    val unconvertedNetCentsByCurrency: Map<String, Long> = emptyMap()
)

/**
 * Observes a single person, their full debt list and their payment ledger.
 * The net balance is converted into primaryCurrency, matching the
 * dashboard — individual debts keep their own currencies.
 */
class GetPersonDetailUseCase(
    private val repository: DebtRepository,
    private val currencyConversion: CurrencyConversionUseCase
) {
    operator fun invoke(personId: String, primaryCurrency: String): Flow<PersonDetailData> {
        return combine(
            repository.observePerson(personId),
            repository.observeDebtsForPerson(personId),
            repository.observePaymentsForPerson(personId)
        ) { person, debts, payments ->
            var net = 0L
            val unconverted = mutableMapOf<String, Long>()
            for (debt in debts.filter { !it.isSettled }) {
                val signedAmount = when (debt.type) {
                    DebtType.THEY_OWE_ME -> debt.amountCents
                    DebtType.I_OWE_THEM -> -debt.amountCents
                }
                val convertedMagnitude = currencyConversion.convert(
                    cents = debt.amountCents,
                    fromCurrency = debt.currency,
                    toCurrency = primaryCurrency
                )
                if (convertedMagnitude == null) {
                    unconverted.merge(debt.currency, signedAmount, Long::plus)
                } else {
                    net += when (debt.type) {
                        DebtType.THEY_OWE_ME -> convertedMagnitude
                        DebtType.I_OWE_THEM -> -convertedMagnitude
                    }
                }
            }
            PersonDetailData(
                person = person,
                debts = debts,
                payments = payments,
                netCents = net,
                netCurrency = primaryCurrency,
                unconvertedNetCentsByCurrency = unconverted
            )
        }
    }
}
