package dev.lciszewski27.whereismymoney.data.repository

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

class DebtRepositoryImpl(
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
        categoryId = categoryId
    )

    private fun Debt.toEntity(): DebtEntity = DebtEntity(
        id = id, personId = personId, amountCents = amountCents,
        currency = currency, type = type.dbValue,
        description = description, timestamp = timestamp,
        dueDateMillis = dueDateMillis, isSettled = isSettled,
        categoryId = categoryId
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

    private fun Payment.toEntity(): PaymentEntity = PaymentEntity(
        id = id, debtId = debtId, personId = personId,
        amountCents = amountCents, currency = currency,
        timestamp = timestamp, kind = kind.dbValue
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
                
                personDebts.forEach { debtEntity ->
                    val converted = currencyConversion.convert(
                        cents = debtEntity.amountCents,
                        fromCurrency = debtEntity.currency,
                        toCurrency = primaryCurrency
                    )
                    if (debtEntity.type == DebtType.THEY_OWE_ME.dbValue) {
                        balance += converted
                    } else {
                        balance -= converted
                    }
                }
                
                personEntity.toDomain().copy(
                    balanceCents = balance,
                    currency = primaryCurrency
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

    override suspend fun settleAllForPerson(personId: String) =
        debtDao.settleAllForPerson(personId)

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
        debtDao.clearCategory(id)
        categoryDao.deleteById(id)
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

            for (debt in debts) {
                val converted = currencyConversion.convert(
                    cents = debt.amountCents,
                    fromCurrency = debt.currency,
                    toCurrency = primaryCurrency
                )
                when (debt.type) {
                    DebtType.THEY_OWE_ME -> receivables += converted
                    DebtType.I_OWE_THEM -> payables += converted
                }
            }

            DashboardSummary(
                totalReceivablesCents = receivables,
                totalPayablesCents = payables,
                primaryCurrency = primaryCurrency,
                netBalanceCents = receivables - payables,
                totalActiveDebts = debts.size,
                activeCurrencies = debts.map { it.currency }.toSet()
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

        // Convert totals to primary currency
        var totalActiveCents = 0L
        var totalSettledCents = 0L
        var totalReceivablesCents = 0L
        var totalPayablesCents = 0L

        for (debt in allDebts) {
            val converted = currencyConversion.convert(debt.amountCents, debt.currency, primaryCurrency)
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

        // Build monthly trends from all debts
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
            for (d in debts) {
                val converted = currencyConversion.convert(d.amountCents, d.currency, primaryCurrency)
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
                netCents = receivables - payables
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
            primaryCurrency = primaryCurrency
        )
    }

    override fun observeAllDebtsAscending(): Flow<List<Debt>> =
        debtDao.observeAllAscending().map { list -> list.map { it.toDomain() } }

    // ── Payments (audit ledger) ────────────────────────────────────────

    override suspend fun recordPayment(payment: Payment) =
        paymentDao.insert(payment.toEntity())

    override fun observePaymentsForPerson(personId: String): Flow<List<Payment>> =
        paymentDao.observeForPerson(personId).map { list -> list.map { it.toDomain() } }

    override fun observePaymentsForDebt(debtId: String): Flow<List<Payment>> =
        paymentDao.observeForDebt(debtId).map { list -> list.map { it.toDomain() } }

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