package dev.lciszewski27.whereismymoney.domain.repository

import dev.lciszewski27.whereismymoney.domain.model.Category
import dev.lciszewski27.whereismymoney.domain.model.DashboardSummary
import dev.lciszewski27.whereismymoney.domain.model.Debt
import dev.lciszewski27.whereismymoney.domain.model.DebtType
import dev.lciszewski27.whereismymoney.domain.model.ExchangeRate
import dev.lciszewski27.whereismymoney.domain.model.Payment
import dev.lciszewski27.whereismymoney.domain.model.Person
import dev.lciszewski27.whereismymoney.domain.model.StatsMonthlyTrend
import dev.lciszewski27.whereismymoney.domain.model.StatsSummary
import kotlinx.coroutines.flow.Flow

/**
 * Single source of truth for all person, debt, and category data.
 */
interface DebtRepository {

    // ── Persons ──────────────────────────────────────────────────────

    fun observePersons(): Flow<List<Person>>
    fun observePersonsWithBalance(primaryCurrency: String): Flow<List<Person>>
    fun observePerson(id: String): Flow<Person?>
    suspend fun getPerson(id: String): Person?
    fun searchPersons(query: String): Flow<List<Person>>
    suspend fun insertPerson(person: Person)
    /** Update in place. Safe for persons that already own debts (see impl). */
    suspend fun updatePerson(person: Person)
    suspend fun deletePerson(id: String)

    // ── Debts ────────────────────────────────────────────────────────

    fun observeAllDebts(): Flow<List<Debt>>
    fun observeDebtsForPerson(personId: String): Flow<List<Debt>>
    fun observeActiveDebts(): Flow<List<Debt>>
    fun observeDebtsByType(type: DebtType): Flow<List<Debt>>
    suspend fun getDebt(id: String): Debt?
    suspend fun insertDebt(debt: Debt)
    suspend fun updateDebt(debt: Debt)
    suspend fun deleteDebt(id: String)

    // ── Settlement operations (transactional) ─────────────────────────
    // Each of these writes debt rows AND payment-ledger rows, so each runs
    // in a single Room transaction in the implementation: either every
    // write lands or none does. All are idempotent — repeating an operation
    // that already happened (double tap, retried coroutine) is a no-op
    // rather than a duplicate payment.

    /**
     * Mark [debtId] fully settled and record a FULL payment for its full
     * remaining amount, atomically. Returns false (no-op) when the debt
     * does not exist or is already settled.
     */
    suspend fun settleDebt(debtId: String): Boolean

    /**
     * Record a payment of [amountCents] against [debtId], atomically.
     * An amount >= the debt settles it in full; a smaller amount settles
     * the original debt, records a PARTIAL payment, and spawns an active
     * remainder debt linked to that payment (`originPaymentId`) so the
     * payment can be reversed exactly later. Returns false (no-op) when
     * the debt does not exist, is already settled, or amount <= 0.
     */
    suspend fun makePartialPayment(debtId: String, amountCents: Long): Boolean

    /**
     * Settle every active debt of [personId] and record a SETTLE_ALL payment
     * per debt, all in one transaction. Returns how many debts were settled
     * by this call (0 when there was nothing active).
     */
    suspend fun settleAllForPerson(personId: String): Int

    /**
     * Undo the settlement of [debtId]: reverses its latest payment (see
     * [reversePayment]), which restores the outstanding amount and reopens
     * the debt; a debt settled before the payment ledger existed (no
     * payments) is simply reopened. Returns false when the debt does not
     * exist or is not settled.
     */
    suspend fun undoSettlement(debtId: String): Boolean

    /**
     * Reverse a single recorded payment: deletes the payment row and
     * restores the corresponding outstanding amount to the debt chain it
     * belongs to, atomically. Returns false when the payment does not exist.
     */
    suspend fun reversePayment(paymentId: String): Boolean

    /**
     * Insert [debts] (and optionally a brand-new [newPerson] they belong to)
     * in one transaction — e.g. a split expense creating one debt per
     * participant either lands completely or not at all.
     */
    suspend fun insertDebtsAtomically(debts: List<Debt>, newPerson: Person? = null)

    // ── Categories ───────────────────────────────────────────────────

    fun observeCategories(): Flow<List<Category>>
    suspend fun getCategories(): List<Category>
    suspend fun insertCategory(category: Category)
    suspend fun deleteCategory(id: String)

    // ── Aggregates ───────────────────────────────────────────────────

    fun observeDashboardSummary(primaryCurrency: String): Flow<DashboardSummary>
    suspend fun getActiveCurrencies(): List<String>

    // ── Payments (audit ledger) ────────────────────────────────────────
    // Payments are created only by the transactional settlement operations
    // above. There is intentionally no bare "recordPayment" write: a ledger
    // row written without the matching debt update is exactly how the
    // history and the balances drift apart.

    fun observePaymentsForPerson(personId: String): Flow<List<Payment>>
    fun observePaymentsForDebt(debtId: String): Flow<List<Payment>>
    suspend fun getPaymentsForDebt(debtId: String): List<Payment>
    suspend fun getPayment(id: String): Payment?

    // ── Exchange rates (persisted) ─────────────────────────────────────

    fun observeExchangeRates(): Flow<List<ExchangeRate>>
    suspend fun getExchangeRates(): List<ExchangeRate>
    suspend fun setExchangeRate(from: String, to: String, rate: Double)
    suspend fun removeExchangeRate(from: String, to: String)

    // ── Stats ────────────────────────────────────────────────────────

    suspend fun getStatsSummary(primaryCurrency: String): StatsSummary
    fun observeAllDebtsAscending(): Flow<List<Debt>>
}