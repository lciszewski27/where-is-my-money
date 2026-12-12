package dev.lciszewski27.whereismymoney.data.repository

import androidx.room.withTransaction
import dev.lciszewski27.whereismymoney.data.local.AppDatabase
import dev.lciszewski27.whereismymoney.data.local.dao.CategoryDao
import dev.lciszewski27.whereismymoney.data.local.dao.DebtDao
import dev.lciszewski27.whereismymoney.data.local.dao.ExchangeRateDao
import dev.lciszewski27.whereismymoney.data.local.dao.PaymentDao
import dev.lciszewski27.whereismymoney.data.local.dao.PersonDao
import dev.lciszewski27.whereismymoney.data.local.entity.CategoryEntity
import dev.lciszewski27.whereismymoney.data.local.entity.DebtEntity
import dev.lciszewski27.whereismymoney.data.local.entity.ExchangeRateEntity
import dev.lciszewski27.whereismymoney.data.local.entity.PaymentEntity
import dev.lciszewski27.whereismymoney.data.local.entity.PersonEntity
import dev.lciszewski27.whereismymoney.domain.model.Category
import dev.lciszewski27.whereismymoney.domain.model.DashboardSummary
import dev.lciszewski27.whereismymoney.domain.model.Debt
import dev.lciszewski27.whereismymoney.domain.model.DebtType
import dev.lciszewski27.whereismymoney.domain.model.ExchangeRate
import dev.lciszewski27.whereismymoney.domain.model.Payment
import dev.lciszewski27.whereismymoney.domain.model.PaymentKind
import dev.lciszewski27.whereismymoney.domain.model.Person
import dev.lciszewski27.whereismymoney.domain.model.StatsMonthlyTrend
import dev.lciszewski27.whereismymoney.domain.model.StatsSummary
import dev.lciszewski27.whereismymoney.domain.repository.DebtRepository
import dev.lciszewski27.whereismymoney.domain.usecase.CurrencyConversionUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Single source of truth for all person, debt, and category data.
 *
 * Settlement writes (settle / partial payment / settle-all / undo / reverse)
 * live here, not in ViewModels: each one touches debt rows AND payment
 * ledger rows, so each runs inside one Room transaction (`withTransaction`
 * on [database]). Either every write lands or none does — a debt can no
 * longer end up marked settled with no payment row, or vice versa, if the
 * process dies or a later write fails. Every operation re-reads its debt(s)
 * inside the transaction and no-ops when they are already in the target
 * state, which makes repeated execution (double tap, retried coroutine)
 * harmless instead of duplicating payments.
 */
class DebtRepositoryImpl(
    private val database: AppDatabase,
    private val personDao: PersonDao,
    private val debtDao: DebtDao,
    private val categoryDao: CategoryDao,
    private val paymentDao: PaymentDao,
    private val exchangeRateDao: ExchangeRateDao,
    private val currencyConversion: CurrencyConversionUseCase
) : DebtRepository {

    // ── mapping helpers ──────────────────────────────────────────────

    private fun PersonEntity.toDomain(): Person = Person(
        id = id, name = name, colorSeed = colorSeed, createdAt = createdAt
    )

    private fun Person.toEntity(): PersonEntity = PersonEntity(
        id = id, name = name, colorSeed = colorSeed, createdAt = createdAt
    )

    private fun DebtEntity.toDomain(): Debt = Debt(
        id = id, personId = personId, amountCents = amountCents,
        currency = currency, type = DebtType.fromDb(type),
        description = description, timestamp = timestamp,
        dueDateMillis = dueDateMillis, isSettled = isSettled,
        categoryId = categoryId, originPaymentId = originPaymentId
    )

    private fun Debt.toEntity(): DebtEntity = DebtEntity(
        id = id, personId = personId, amountCents = amountCents,
        currency = currency, type = type.dbValue,
        description = description, timestamp = timestamp,
        dueDateMillis = dueDateMillis, isSettled = isSettled,
        categoryId = categoryId, originPaymentId = originPaymentId
    )

    private fun CategoryEntity.toDomain(): Category = Category(
        id = id, name = name, colorSeed = colorSeed, createdAt = createdAt
    )

    private fun Category.toEntity(): CategoryEntity = CategoryEntity(
        id = id, name = name, colorSeed = colorSeed, createdAt = createdAt
    )

    private fun PaymentEntity.toDomain(): Payment = Payment(
        id = id, debtId = debtId, personId = personId,
        amountCents = amountCents, currency = currency,
        timestamp = timestamp, kind = PaymentKind.fromDb(kind)
    )

    private fun ExchangeRateEntity.toDomain(): ExchangeRate = ExchangeRate(
        fromCurrency = fromCurrency, toCurrency = toCurrency, rate = rate
    )

    // ── Persons ──────────────────────────────────────────────────────

    override fun observePersons(): Flow<List<Person>> =
        personDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observePersonsWithBalance(primaryCurrency: String): Flow<List<Person>> {
        // Include the rate table: a changed rate must recompute balances.
        // Without it these totals keep showing conversions from the old
        // rates until some unrelated debt/person row happens to change.
        return combine(
            personDao.observeAll(),
            debtDao.observeActive(),
            exchangeRateDao.observeAll()
        ) { personEntities, debtEntities, _ ->
            val debtsByPerson = debtEntities.groupBy { it.personId }

            personEntities.map { personEntity ->
                val personDebts = debtsByPerson[personEntity.id] ?: emptyList()
                var balance = 0L
                // Debts whose currency has no rate into the primary currency
                // are excluded from the converted balance (never 1:1) and
                // reported separately.
                val unconvertedCurrencies = mutableSetOf<String>()

                personDebts.forEach { debtEntity ->
                    val converted = currencyConversion.convert(
                        cents = debtEntity.amountCents,
                        fromCurrency = debtEntity.currency,
                        toCurrency = primaryCurrency
                    )
                    if (converted == null) {
                        unconvertedCurrencies += debtEntity.currency
                    } else if (debtEntity.type == DebtType.THEY_OWE_ME.dbValue) {
                        balance += converted
                    } else {
                        balance -= converted
                    }
                }

                personEntity.toDomain().copy(
                    balanceCents = balance,
                    currency = primaryCurrency,
                    unconvertedCurrencies = unconvertedCurrencies.sorted()
                )
            }
        }
    }

    override fun observePerson(id: String): Flow<Person?> =
        personDao.observeById(id).map { it?.toDomain() }

    override suspend fun getPerson(id: String): Person? =
        personDao.getById(id)?.toDomain()

    override fun searchPersons(query: String): Flow<List<Person>> =
        personDao.search(query).map { list -> list.map { it.toDomain() } }

    override suspend fun insertPerson(person: Person) =
        personDao.insert(person.toEntity())

    override suspend fun updatePerson(person: Person) =
        personDao.update(person.toEntity())

    override suspend fun deletePerson(id: String) =
        personDao.deleteById(id)

    // ── Debts ────────────────────────────────────────────────────────

    override fun observeAllDebts(): Flow<List<Debt>> =
        debtDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeDebtsForPerson(personId: String): Flow<List<Debt>> =
        debtDao.observeByPerson(personId).map { list -> list.map { it.toDomain() } }

    override fun observeActiveDebts(): Flow<List<Debt>> =
        debtDao.observeActive().map { list -> list.map { it.toDomain() } }

    override fun observeDebtsByType(type: DebtType): Flow<List<Debt>> =
        debtDao.observeByType(type.dbValue).map { list -> list.map { it.toDomain() } }

    override suspend fun getDebt(id: String): Debt? =
        debtDao.getById(id)?.toDomain()

    override suspend fun insertDebt(debt: Debt) =
        debtDao.insert(debt.toEntity())

    override suspend fun updateDebt(debt: Debt) =
        debtDao.update(debt.toEntity())

    override suspend fun deleteDebt(id: String) =
        debtDao.deleteById(id)

    override suspend fun insertDebtsAtomically(debts: List<Debt>, newPerson: Person?) {
        database.withTransaction {
            newPerson?.let { personDao.insert(it.toEntity()) }
            debts.forEach { debtDao.insert(it.toEntity()) }
        }
    }

    // ── Settlement operations (transactional) ─────────────────────────

    override suspend fun settleDebt(debtId: String): Boolean =
        database.withTransaction {
            // Re-read inside the transaction: a concurrent/retried call that
            // already settled this debt makes this one a no-op.
            val debt = debtDao.getById(debtId) ?: return@withTransaction false
            if (debt.isSettled || debt.amountCents <= 0L) return@withTransaction false
            debtDao.update(debt.copy(isSettled = true))
            paymentDao.insert(
                PaymentEntity(
                    debtId = debt.id,
                    personId = debt.personId,
                    amountCents = debt.amountCents,
                    currency = debt.currency,
                    timestamp = System.currentTimeMillis(),
                    kind = PaymentKind.FULL.dbValue
                )
            )
            true
        }

    override suspend fun makePartialPayment(debtId: String, amountCents: Long): Boolean =
        database.withTransaction {
            val debt = debtDao.getById(debtId) ?: return@withTransaction false
            if (debt.isSettled || debt.amountCents <= 0L || amountCents <= 0L) {
                return@withTransaction false
            }
            val now = System.currentTimeMillis()
            if (amountCents >= debt.amountCents) {
                // Covers the whole remaining amount: a full settlement.
                debtDao.update(debt.copy(isSettled = true))
                paymentDao.insert(
                    PaymentEntity(
                        debtId = debt.id,
                        personId = debt.personId,
                        amountCents = debt.amountCents,
                        currency = debt.currency,
                        timestamp = now,
                        kind = PaymentKind.FULL.dbValue
                    )
                )
                return@withTransaction true
            }
            // Partial: settle the original (its amount stays as the historic
            // record), record the payment, and spawn the remainder as a new
            // active debt linked back to this payment via originPaymentId.
            val paymentId = UUID.randomUUID().toString()
            debtDao.update(debt.copy(isSettled = true))
            paymentDao.insert(
                PaymentEntity(
                    id = paymentId,
                    debtId = debt.id,
                    personId = debt.personId,
                    amountCents = amountCents,
                    currency = debt.currency,
                    timestamp = now,
                    kind = PaymentKind.PARTIAL.dbValue
                )
            )
            debtDao.insert(
                debt.copy(
                    id = UUID.randomUUID().toString(),
                    amountCents = debt.amountCents - amountCents,
                    timestamp = now,
                    isSettled = false,
                    originPaymentId = paymentId
                )
            )
            true
        }

    override suspend fun settleAllForPerson(personId: String): Int =
        database.withTransaction {
            val active = debtDao.getActiveByPerson(personId)
            val now = System.currentTimeMillis()
            for (debt in active) {
                debtDao.update(debt.copy(isSettled = true))
                paymentDao.insert(
                    PaymentEntity(
                        debtId = debt.id,
                        personId = debt.personId,
                        amountCents = debt.amountCents,
                        currency = debt.currency,
                        timestamp = now,
                        kind = PaymentKind.SETTLE_ALL.dbValue
                    )
                )
            }
            active.size
        }

    override suspend fun undoSettlement(debtId: String): Boolean =
        database.withTransaction {
            val debt = debtDao.getById(debtId) ?: return@withTransaction false
            if (!debt.isSettled) return@withTransaction false
            val latest = paymentDao.getForDebt(debtId)
                .maxByOrNull { it.timestamp }
            if (latest == null) {
                // Settled before the payment ledger existed (or imported
                // without payments): reopening cannot orphan a ledger row.
                debtDao.update(debt.copy(isSettled = false))
            } else {
                reversePaymentLocked(latest)
            }
            true
        }

    override suspend fun reversePayment(paymentId: String): Boolean =
        database.withTransaction {
            val payment = paymentDao.getById(paymentId) ?: return@withTransaction false
            reversePaymentLocked(payment)
        }

    /**
     * Deletes [payment] and restores its amount to the outstanding balance.
     * MUST be called inside a transaction (all callers do); throwing here
     * rolls the whole reversal back.
     */
    private suspend fun reversePaymentLocked(payment: PaymentEntity): Boolean {
        val debt = debtDao.getById(payment.debtId) ?: return false
        when (PaymentKind.fromDb(payment.kind)) {
            PaymentKind.FULL, PaymentKind.SETTLE_ALL -> {
                paymentDao.deleteById(payment.id)
                // Reopen for whatever the debt's amount is not still covered
                // by other payments (normally the payment just deleted, so
                // the full original amount). If other payments still cover
                // it entirely, it correctly stays settled.
                val remainingPaid = paymentDao.getForDebt(debt.id)
                    .filter { it.currency == debt.currency }
                    .sumOf { it.amountCents }
                val outstanding = debt.amountCents - remainingPaid
                debtDao.update(
                    debt.copy(
                        isSettled = outstanding <= 0L,
                        amountCents = if (outstanding > 0L) outstanding else debt.amountCents
                    )
                )
            }
            PaymentKind.PARTIAL -> reversePartialPaymentLocked(payment, debt)
        }
        return true
    }

    private suspend fun reversePartialPaymentLocked(
        payment: PaymentEntity,
        parent: DebtEntity
    ) {
        val child = findRemainderChild(parent, payment)
        paymentDao.deleteById(payment.id)
        if (child == null) {
            // The remainder row no longer exists (the user deleted it, or a
            // legacy partial whose remainder was never written). Restore
            // only the reversed amount as an active slice on the parent —
            // resurrecting the full original would silently un-delete a
            // remainder the user removed on purpose. Global sums stay
            // consistent: paid drops by the payment, outstanding rises by
            // the same amount.
            debtDao.update(
                parent.copy(isSettled = false, amountCents = payment.amountCents)
            )
            return
        }
        val childPayments = paymentDao.getForDebt(child.id)
        if (!child.isSettled && childPayments.isEmpty()) {
            // Nothing after this payment touched the remainder: merge it
            // back into the parent and reopen the parent at its original
            // amount (minus any other payments still on it).
            debtDao.deleteById(child.id)
            val remainingPaid = paymentDao.getForDebt(parent.id)
                .filter { it.currency == parent.currency }
                .sumOf { it.amountCents }
            val outstanding = parent.amountCents - remainingPaid
            debtDao.update(
                parent.copy(
                    isSettled = outstanding <= 0L,
                    amountCents = if (outstanding > 0L) outstanding else parent.amountCents
                )
            )
            return
        }
        // The chain has moved on (later payments against the remainder):
        // keep the settled ancestors as history and add the reversed amount
        // back at the chain tip, so reversing one payment out of several
        // increases the outstanding balance by exactly that payment.
        val tip = findChainTip(child)
        if (!tip.isSettled) {
            debtDao.update(tip.copy(amountCents = tip.amountCents + payment.amountCents))
        } else {
            // Chain was paid in full: reopen the tip for exactly the
            // reversed amount. The tip's own payments stay in the ledger
            // (that money did move); ledger paid-sum drops by the reversed
            // payment and outstanding rises by the same amount.
            debtDao.update(
                tip.copy(isSettled = false, amountCents = payment.amountCents)
            )
        }
    }

    /**
     * The remainder debt spawned by [payment], via its `originPaymentId`
     * link. For remainders created before schema v4 (no link), falls back
     * to a deterministic match: same person/type/currency/description/
     * category, amount exactly the parent's remainder, not before the
     * payment — earliest such row wins.
     */
    private suspend fun findRemainderChild(
        parent: DebtEntity,
        payment: PaymentEntity
    ): DebtEntity? {
        debtDao.getByOriginPaymentId(payment.id)?.let { return it }
        val expectedRemainder = parent.amountCents - payment.amountCents
        if (expectedRemainder <= 0L) return null
        return debtDao.getByPerson(parent.personId)
            .filter { candidate ->
                candidate.id != parent.id &&
                    candidate.type == parent.type &&
                    candidate.currency == parent.currency &&
                    candidate.description == parent.description &&
                    candidate.categoryId == parent.categoryId &&
                    candidate.amountCents == expectedRemainder &&
                    candidate.timestamp >= payment.timestamp
            }
            .minByOrNull { it.timestamp }
    }

    /** Follows partial-payment remainders from [start] to the end of its chain. */
    private suspend fun findChainTip(start: DebtEntity): DebtEntity {
        var current = start
        val seen = mutableSetOf<String>()
        while (current.isSettled && seen.add(current.id)) {
            val settlingPartial = paymentDao.getForDebt(current.id)
                .firstOrNull { it.kind == PaymentKind.PARTIAL.dbValue }
                ?: break
            current = findRemainderChild(current, settlingPartial) ?: break
        }
        return current
    }

    // ── Categories ───────────────────────────────────────────────────

    override fun observeCategories(): Flow<List<Category>> =
        categoryDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getCategories(): List<Category> =
        categoryDao.getAll().map { it.toDomain() }

    override suspend fun insertCategory(category: Category) =
        categoryDao.insert(category.toEntity())

    override suspend fun deleteCategory(id: String) {
        // Debts keep a nullable categoryId with no FK, so deleting the
        // category alone leaves a dangling id: those debts vanish into a
        // null bucket now, and would silently re-attach to any future
        // category reusing the same id (e.g. from an imported backup).
        // Both writes are one transaction so the clear cannot land without
        // the delete (or vice versa).
        database.withTransaction {
            debtDao.clearCategory(id)
            categoryDao.deleteById(id)
        }
    }

    // ── Aggregates ───────────────────────────────────────────────────

    override fun observeDashboardSummary(primaryCurrency: String): Flow<DashboardSummary> {
        // Rate changes must re-emit so converted totals stay fresh.
        return combine(
            debtDao.observeActive(),
            exchangeRateDao.observeAll()
        ) { entities, _ ->
            val debts = entities.map { it.toDomain() }
            var receivables = 0L
            var payables = 0L
            // Amounts with no rate into the primary currency: excluded from
            // the converted totals, bucketed per original currency instead.
            val unconvertedReceivables = mutableMapOf<String, Long>()
            val unconvertedPayables = mutableMapOf<String, Long>()

            for (debt in debts) {
                val converted = currencyConversion.convert(
                    cents = debt.amountCents,
                    fromCurrency = debt.currency,
                    toCurrency = primaryCurrency
                )
                when (debt.type) {
                    DebtType.THEY_OWE_ME -> {
                        if (converted == null) {
                            unconvertedReceivables.merge(debt.currency, debt.amountCents, Long::plus)
                        } else {
                            receivables += converted
                        }
                    }
                    DebtType.I_OWE_THEM -> {
                        if (converted == null) {
                            unconvertedPayables.merge(debt.currency, debt.amountCents, Long::plus)
                        } else {
                            payables += converted
                        }
                    }
                }
            }

            DashboardSummary(
                totalReceivablesCents = receivables,
                totalPayablesCents = payables,
                primaryCurrency = primaryCurrency,
                netBalanceCents = receivables - payables,
                totalActiveDebts = debts.size,
                activeCurrencies = debts.map { it.currency }.toSet(),
                unconvertedReceivablesCentsByCurrency = unconvertedReceivables,
                unconvertedPayablesCentsByCurrency = unconvertedPayables
            )
        }
    }

    override suspend fun getActiveCurrencies(): List<String> {
        return debtDao.getActiveCurrencies()
    }

    // ── Stats ────────────────────────────────────────────────────────

    override suspend fun getStatsSummary(primaryCurrency: String): StatsSummary {
        val allEntities = debtDao.getAllIncludingSettled()
        val allDebts = allEntities.map { it.toDomain() }

        val activeDebts = allDebts.filter { !it.isSettled }
        val settledDebts = allDebts.filter { it.isSettled }

        // Convert totals to primary currency. Amounts without a rate are
        // excluded from every converted total and bucketed per currency.
        var totalActiveCents = 0L
        var totalSettledCents = 0L
        var totalReceivablesCents = 0L
        var totalPayablesCents = 0L
        val unconvertedActive = mutableMapOf<String, Long>()
        val unconvertedSettled = mutableMapOf<String, Long>()

        for (debt in allDebts) {
            val converted = currencyConversion.convert(debt.amountCents, debt.currency, primaryCurrency)
            if (converted == null) {
                val bucket = if (debt.isSettled) unconvertedSettled else unconvertedActive
                bucket.merge(debt.currency, debt.amountCents, Long::plus)
                continue
            }
            if (debt.isSettled) {
                totalSettledCents += converted
            } else {
                totalActiveCents += converted
            }
            // Receivables/payables are *current* claims, so only active
            // debts count. Settled debt (including the original that a
            // partial payoff closed) is tracked separately in
            // totalSettledCents — including it here would show the full
            // original plus the remaining balance and contradict the
            // dashboard, which uses active debts only.
            if (!debt.isSettled) {
                when (debt.type) {
                    DebtType.THEY_OWE_ME -> totalReceivablesCents += converted
                    DebtType.I_OWE_THEM -> totalPayablesCents += converted
                }
            }
        }

        // Build monthly trends from all debts (converted amounts only;
        // months containing unconvertible debts are flagged).
        val monthlyMap = mutableMapOf<String, MutableList<Debt>>()
        for (debt in allDebts) {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = debt.timestamp }
            // Locale.ROOT: this key is a stable "YYYY-MM" identifier that the chart
            // slices and splits positionally, not a display string.
            val key = String.format(
                java.util.Locale.ROOT,
                "%04d-%02d",
                cal.get(java.util.Calendar.YEAR),
                cal.get(java.util.Calendar.MONTH) + 1
            )
            monthlyMap.getOrPut(key) { mutableListOf() }.add(debt)
        }

        val monthlyTrends = monthlyMap.entries.sortedBy { it.key }.map { (key, debts) ->
            val parts = key.split("-")
            var receivables = 0L
            var payables = 0L
            var hasUnconverted = false
            for (d in debts) {
                val converted = currencyConversion.convert(d.amountCents, d.currency, primaryCurrency)
                if (converted == null) {
                    hasUnconverted = true
                    continue
                }
                when (d.type) {
                    DebtType.THEY_OWE_ME -> receivables += converted
                    DebtType.I_OWE_THEM -> payables += converted
                }
            }
            StatsMonthlyTrend(
                yearMonth = key,
                year = parts[0].toIntOrNull() ?: 0,
                month = parts.getOrNull(1)?.toIntOrNull() ?: 0,
                receivablesCents = receivables,
                payablesCents = payables,
                netCents = receivables - payables,
                hasUnconvertedAmounts = hasUnconverted
            )
        }

        return StatsSummary(
            totalActiveCents = totalActiveCents,
            totalSettledCents = totalSettledCents,
            totalReceivablesCents = totalReceivablesCents,
            totalPayablesCents = totalPayablesCents,
            activeDebtCount = activeDebts.size,
            settledDebtCount = settledDebts.size,
            monthlyTrends = monthlyTrends,
            activeDebts = activeDebts,
            settledDebts = settledDebts,
            primaryCurrency = primaryCurrency,
            unconvertedActiveCentsByCurrency = unconvertedActive,
            unconvertedSettledCentsByCurrency = unconvertedSettled
        )
    }

    override fun observeAllDebtsAscending(): Flow<List<Debt>> =
        debtDao.observeAllAscending().map { list -> list.map { it.toDomain() } }

    // ── Payments (audit ledger) ────────────────────────────────────────

    override fun observePaymentsForPerson(personId: String): Flow<List<Payment>> =
        paymentDao.observeForPerson(personId).map { list -> list.map { it.toDomain() } }

    override fun observePaymentsForDebt(debtId: String): Flow<List<Payment>> =
        paymentDao.observeForDebt(debtId).map { list -> list.map { it.toDomain() } }

    override suspend fun getPaymentsForDebt(debtId: String): List<Payment> =
        paymentDao.getForDebt(debtId).map { it.toDomain() }

    override suspend fun getPayment(id: String): Payment? =
        paymentDao.getById(id)?.toDomain()

    // ── Exchange rates (persisted) ─────────────────────────────────────

    override fun observeExchangeRates(): Flow<List<ExchangeRate>> =
        exchangeRateDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getExchangeRates(): List<ExchangeRate> =
        exchangeRateDao.getAll().map { it.toDomain() }

    override suspend fun setExchangeRate(from: String, to: String, rate: Double) {
        // Validate through the conversion engine, then persist.
        currencyConversion.setRate(from, to, rate)
        if (currencyConversion.findRate(from, to) == rate) {
            exchangeRateDao.upsert(
                ExchangeRateEntity(
                    fromCurrency = from,
                    toCurrency = to,
                    rate = rate,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    override suspend fun removeExchangeRate(from: String, to: String) {
        currencyConversion.removeRate(from, to)
        exchangeRateDao.delete(from, to)
    }
}
