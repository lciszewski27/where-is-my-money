package dev.lciszewski27.whereismymoney

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lciszewski27.whereismymoney.data.local.AppDatabase
import dev.lciszewski27.whereismymoney.data.local.BackupData
import dev.lciszewski27.whereismymoney.data.local.BackupService
import dev.lciszewski27.whereismymoney.data.local.entity.DebtEntity
import dev.lciszewski27.whereismymoney.data.local.entity.PaymentEntity
import dev.lciszewski27.whereismymoney.data.local.entity.PersonEntity
import dev.lciszewski27.whereismymoney.data.repository.DebtRepositoryImpl
import dev.lciszewski27.whereismymoney.domain.model.DebtType
import dev.lciszewski27.whereismymoney.domain.model.PaymentKind
import dev.lciszewski27.whereismymoney.domain.model.Person
import dev.lciszewski27.whereismymoney.domain.usecase.CurrencyConversionUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Instrumented tests for the transactional financial operations in
 * [DebtRepositoryImpl], run against a real in-memory Room database.
 * The invariants under test: debt state and the payment ledger always move
 * together, every operation is idempotent, and reversing a payment
 * restores exactly its amount as outstanding — never more, never twice.
 */
@RunWith(AndroidJUnit4::class)
class FinancialRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: DebtRepositoryImpl

    private fun person(name: String = "Alice"): Person = Person(
        id = UUID.randomUUID().toString(),
        name = name,
        colorSeed = 42L,
        createdAt = 1000L
    )

    private fun debt(
        personId: String,
        amountCents: Long,
        currency: String = "PLN",
        type: DebtType = DebtType.THEY_OWE_ME
    ) = dev.lciszewski27.whereismymoney.domain.model.Debt(
        id = UUID.randomUUID().toString(),
        personId = personId,
        amountCents = amountCents,
        currency = currency,
        type = type,
        description = "test debt",
        timestamp = 2000L,
        dueDateMillis = null,
        isSettled = false
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DebtRepositoryImpl(
            database = db,
            personDao = db.personDao(),
            debtDao = db.debtDao(),
            categoryDao = db.categoryDao(),
            paymentDao = db.paymentDao(),
            exchangeRateDao = db.exchangeRateDao(),
            currencyConversion = CurrencyConversionUseCase()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun activeSumFor(personId: String): Long =
        repository.observeDebtsForPerson(personId).first()
            .filter { !it.isSettled }
            .sumOf { it.amountCents }

    // ── Full settlement ───────────────────────────────────────────────

    @Test
    fun settleDebt_marksSettledAndRecordsExactlyOneFullPayment() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        assertTrue(repository.settleDebt(d.id))

        val settled = repository.getDebt(d.id)!!
        assertTrue(settled.isSettled)
        val payments = repository.getPaymentsForDebt(d.id)
        assertEquals(1, payments.size)
        assertEquals(PaymentKind.FULL, payments[0].kind)
        assertEquals(1000L, payments[0].amountCents)
        assertEquals(0L, activeSumFor(alice.id))
    }

    @Test
    fun settleDebt_twice_isIdempotentNoDuplicatePayment() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        assertTrue(repository.settleDebt(d.id))
        assertFalse(repository.settleDebt(d.id))
        assertFalse(repository.settleDebt(d.id))

        assertEquals(1, repository.getPaymentsForDebt(d.id).size)
    }

    @Test
    fun settleDebt_unknownDebt_returnsFalse() = runBlocking {
        assertFalse(repository.settleDebt("no-such-debt"))
    }

    // ── Partial payments ──────────────────────────────────────────────

    @Test
    fun partialPayment_settlesOriginalRecordsPaymentSpawnsLinkedRemainder() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        assertTrue(repository.makePartialPayment(d.id, 300L))

        val original = repository.getDebt(d.id)!!
        assertTrue(original.isSettled)
        assertEquals(1000L, original.amountCents) // historic amount preserved

        val payments = repository.getPaymentsForDebt(d.id)
        assertEquals(1, payments.size)
        assertEquals(PaymentKind.PARTIAL, payments[0].kind)
        assertEquals(300L, payments[0].amountCents)

        val all = repository.observeDebtsForPerson(alice.id).first()
        val remainder = all.single { !it.isSettled }
        assertEquals(700L, remainder.amountCents)
        assertEquals(payments[0].id, remainder.originPaymentId)
        assertEquals(700L, activeSumFor(alice.id))
    }

    @Test
    fun partialPayment_repeatedOnSameDebt_isIdempotent() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        assertTrue(repository.makePartialPayment(d.id, 300L))
        // Double-tap / retry against the now-settled original: no-op.
        assertFalse(repository.makePartialPayment(d.id, 300L))
        assertFalse(repository.makePartialPayment(d.id, 500L))

        assertEquals(1, repository.getPaymentsForDebt(d.id).size)
        assertEquals(700L, activeSumFor(alice.id))
        assertEquals(2, repository.observeDebtsForPerson(alice.id).first().size)
    }

    @Test
    fun partialPayment_severalInSequence_sumsToOutstanding() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        assertTrue(repository.makePartialPayment(d.id, 300L))
        val r1 = repository.observeDebtsForPerson(alice.id).first().single { !it.isSettled }
        assertTrue(repository.makePartialPayment(r1.id, 200L))
        val r2 = repository.observeDebtsForPerson(alice.id).first().single { !it.isSettled }
        assertEquals(500L, r2.amountCents)
        assertTrue(repository.makePartialPayment(r2.id, 500L)) // covers rest -> full

        assertEquals(0L, activeSumFor(alice.id))
        val allPayments = repository.observePaymentsForPerson(alice.id).first()
        assertEquals(3, allPayments.size)
        assertEquals(1000L, allPayments.sumOf { it.amountCents })
    }

    @Test
    fun partialPayment_coveringDebt_settlesInFullWithFullPayment() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        assertTrue(repository.makePartialPayment(d.id, 1000L))

        val payments = repository.getPaymentsForDebt(d.id)
        assertEquals(1, payments.size)
        assertEquals(PaymentKind.FULL, payments[0].kind)
        assertEquals(1000L, payments[0].amountCents)
        assertEquals(0L, activeSumFor(alice.id)) // no remainder spawned
    }

    @Test
    fun partialPayment_overpaying_recordsOnlyDebtAmount() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        assertTrue(repository.makePartialPayment(d.id, 1500L))

        val payments = repository.getPaymentsForDebt(d.id)
        assertEquals(1000L, payments.single().amountCents)
    }

    @Test
    fun partialPayment_zeroOrNegative_isNoOp() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        assertFalse(repository.makePartialPayment(d.id, 0L))
        assertFalse(repository.makePartialPayment(d.id, -50L))

        assertFalse(repository.getDebt(d.id)!!.isSettled)
        assertEquals(0, repository.getPaymentsForDebt(d.id).size)
        assertEquals(1000L, activeSumFor(alice.id))
    }

    // ── Settle All ────────────────────────────────────────────────────

    @Test
    fun settleAll_settlesEveryActiveDebtWithPaymentPerDebt() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d1 = debt(alice.id, 1000L)
        val d2 = debt(alice.id, 2500L, currency = "EUR", type = DebtType.I_OWE_THEM)
        val d3 = debt(alice.id, 400L)
        repository.insertDebtsAtomically(listOf(d1, d2, d3))
        repository.settleDebt(d3.id) // already settled before Settle All

        assertEquals(2, repository.settleAllForPerson(alice.id))

        val all = repository.observeDebtsForPerson(alice.id).first()
        assertTrue(all.all { it.isSettled })
        val p1 = repository.getPaymentsForDebt(d1.id)
        val p2 = repository.getPaymentsForDebt(d2.id)
        assertEquals(listOf(PaymentKind.SETTLE_ALL), p1.map { it.kind })
        assertEquals(1000L, p1[0].amountCents)
        assertEquals(listOf(PaymentKind.SETTLE_ALL), p2.map { it.kind })
        assertEquals(2500L, p2[0].amountCents)
        assertEquals("EUR", p2[0].currency)
        // The pre-settled debt kept only its FULL payment, no duplicate.
        assertEquals(listOf(PaymentKind.FULL), repository.getPaymentsForDebt(d3.id).map { it.kind })
    }

    @Test
    fun settleAll_twice_secondCallSettlesNothing() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        repository.insertDebt(debt(alice.id, 700L))

        assertEquals(1, repository.settleAllForPerson(alice.id))
        assertEquals(0, repository.settleAllForPerson(alice.id))
        assertEquals(1, repository.observePaymentsForPerson(alice.id).first().size)
    }

    // ── Undo settlement ───────────────────────────────────────────────

    @Test
    fun undoSettlement_afterFullSettle_reopensAndRemovesPayment() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)
        repository.settleDebt(d.id)

        assertTrue(repository.undoSettlement(d.id))

        val reopened = repository.getDebt(d.id)!!
        assertFalse(reopened.isSettled)
        assertEquals(1000L, reopened.amountCents)
        assertEquals(0, repository.getPaymentsForDebt(d.id).size)
        assertEquals(1000L, activeSumFor(alice.id))
    }

    @Test
    fun undoSettlement_afterPartial_mergesRemainderBackIntoOriginal() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)
        repository.makePartialPayment(d.id, 300L)

        assertTrue(repository.undoSettlement(d.id))

        val reopened = repository.getDebt(d.id)!!
        assertFalse(reopened.isSettled)
        assertEquals(1000L, reopened.amountCents)
        // Remainder row is gone, ledger is empty: no double-counted debt.
        assertEquals(1, repository.observeDebtsForPerson(alice.id).first().size)
        assertEquals(0, repository.getPaymentsForDebt(d.id).size)
        assertEquals(1000L, activeSumFor(alice.id))
    }

    @Test
    fun undoSettlement_onActiveDebt_isNoOp() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        assertFalse(repository.undoSettlement(d.id))
        assertEquals(1000L, activeSumFor(alice.id))
    }

    @Test
    fun settleUndoSettleAgain_recordsFreshSinglePayment() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)

        repository.settleDebt(d.id)
        repository.undoSettlement(d.id)
        assertTrue(repository.settleDebt(d.id))

        // The old toggle bug recorded the FULL payment twice here.
        val payments = repository.getPaymentsForDebt(d.id)
        assertEquals(1, payments.size)
        assertEquals(1000L, payments[0].amountCents)
    }

    // ── Payment reversal ──────────────────────────────────────────────

    @Test
    fun reversePayment_fullPayment_reopensDebt() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)
        repository.settleDebt(d.id)
        val payment = repository.getPaymentsForDebt(d.id).single()

        assertTrue(repository.reversePayment(payment.id))

        assertFalse(repository.getDebt(d.id)!!.isSettled)
        assertEquals(0, repository.getPaymentsForDebt(d.id).size)
        // Reversing again (already gone) is a no-op, not a second credit.
        assertFalse(repository.reversePayment(payment.id))
        assertEquals(1000L, activeSumFor(alice.id))
    }

    @Test
    fun reversePayment_onlyPartial_reopensOriginalInFull() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)
        repository.makePartialPayment(d.id, 300L)
        val payment = repository.getPaymentsForDebt(d.id).single()

        assertTrue(repository.reversePayment(payment.id))

        assertEquals(1000L, activeSumFor(alice.id))
        assertEquals(1, repository.observeDebtsForPerson(alice.id).first().size)
    }

    @Test
    fun reversePayment_oneOfSeveralPartials_restoresExactlyThatAmount() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)
        repository.makePartialPayment(d.id, 300L)
        val r1 = repository.observeDebtsForPerson(alice.id).first().single { !it.isSettled }
        repository.makePartialPayment(r1.id, 200L)
        // Chain now: original settled (300 paid), r1 settled (200 paid),
        // tip active 500. Paid = 500, outstanding = 500.
        assertEquals(500L, activeSumFor(alice.id))

        val firstPayment = repository.getPaymentsForDebt(d.id).single()
        assertTrue(repository.reversePayment(firstPayment.id))

        // Only the 300 payment is gone; the 200 stays paid, outstanding 800.
        assertEquals(800L, activeSumFor(alice.id))
        val remaining = repository.observePaymentsForPerson(alice.id).first()
        assertEquals(1, remaining.size)
        assertEquals(200L, remaining[0].amountCents)
    }

    @Test
    fun reversePayment_fullAfterPartial_keepsEarlierPartial() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)
        repository.makePartialPayment(d.id, 300L)
        val r1 = repository.observeDebtsForPerson(alice.id).first().single { !it.isSettled }
        repository.settleDebt(r1.id)
        val full = repository.getPaymentsForDebt(r1.id).single()
        assertEquals(PaymentKind.FULL, full.kind)

        assertTrue(repository.reversePayment(full.id))

        assertEquals(700L, activeSumFor(alice.id))
        assertFalse(repository.getDebt(r1.id)!!.isSettled)
        val remaining = repository.observePaymentsForPerson(alice.id).first()
        assertEquals(listOf(PaymentKind.PARTIAL), remaining.map { it.kind })
    }

    @Test
    fun reversePayment_unknownId_returnsFalse() = runBlocking {
        assertFalse(repository.reversePayment("no-such-payment"))
    }

    // ── Atomicity / rollback ──────────────────────────────────────────

    @Test
    fun insertDebtsAtomically_failureRollsBackEarlierInserts() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val good = debt(alice.id, 1000L)
        val ghost = debt(personId = "person-that-does-not-exist", amountCents = 500L)

        var thrown: Throwable? = null
        try {
            repository.insertDebtsAtomically(listOf(good, ghost))
        } catch (t: Throwable) {
            thrown = t
        }
        assertNotNull("FK violation must abort the insert", thrown)
        // The valid debt inserted before the failure was rolled back too.
        assertEquals(0, repository.observeDebtsForPerson(alice.id).first().size)
    }

    @Test
    fun insertDebtsAtomically_withNewPerson_landsTogether() = runBlocking {
        val bob = person("Bob")
        val d = debt(bob.id, 1234L)

        repository.insertDebtsAtomically(listOf(d), bob)

        assertNotNull(repository.getPerson(bob.id))
        assertEquals(1234L, activeSumFor(bob.id))
    }

    @Test
    fun splitDebts_allSharesLandAndSumToTotal() = runBlocking {
        // Simulates the group-split save: shares from SplitCalculator are
        // inserted as a group or not at all.
        val people = listOf(person("A"), person("B"), person("C"))
        people.forEach { repository.insertPerson(it) }
        val shares = dev.lciszewski27.whereismymoney.domain.util.SplitCalculator
            .equalShares(1000L, people.size)
        val debts = people.mapIndexed { i, p -> debt(p.id, shares[i]) }

        repository.insertDebtsAtomically(debts)

        val stored = repository.observeAllDebts().first()
        assertEquals(1000L, stored.sumOf { it.amountCents })
        assertEquals(3, stored.size)
    }

    // ── Currency aggregates ───────────────────────────────────────────

    @Test
    fun dashboard_convertsWithRateAndBucketsWithoutRate() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        repository.insertDebt(debt(alice.id, 100_000L, currency = "PLN"))
        val eur = debt(alice.id, 10_000L, currency = "EUR") // 100 EUR
        repository.insertDebt(eur)

        // No EUR rate: EUR amount excluded from PLN totals, bucketed apart.
        var summary = repository.observeDashboardSummary("PLN").first()
        assertEquals(100_000L, summary.totalReceivablesCents)
        assertEquals(mapOf("EUR" to 10_000L), summary.unconvertedReceivablesCentsByCurrency)
        assertTrue(summary.hasUnconvertedAmounts)

        repository.setExchangeRate("EUR", "PLN", 4.5)
        summary = repository.observeDashboardSummary("PLN").first()
        assertEquals(145_000L, summary.totalReceivablesCents)
        assertTrue(summary.unconvertedReceivablesCentsByCurrency.isEmpty())

        // Rate change revalues the total but never the stored debt.
        repository.setExchangeRate("EUR", "PLN", 5.0)
        summary = repository.observeDashboardSummary("PLN").first()
        assertEquals(150_000L, summary.totalReceivablesCents)
        assertEquals(10_000L, repository.getDebt(eur.id)!!.amountCents)

        // async rate sync: removing the rate buckets it again.
        repository.removeExchangeRate("EUR", "PLN")
        summary = repository.observeDashboardSummary("PLN").first()
        assertEquals(100_000L, summary.totalReceivablesCents)
        assertEquals(mapOf("EUR" to 10_000L), summary.unconvertedReceivablesCentsByCurrency)
    }

    @Test
    fun personBalance_excludesUnconvertibleAndReportsCurrencies() = runBlocking {
        val alice = person()
        val bob = person("Bob")
        repository.insertPerson(alice)
        repository.insertPerson(bob)
        repository.insertDebt(debt(alice.id, 100_000L, currency = "PLN"))
        repository.insertDebt(debt(bob.id, 5_000L, currency = "USD")) // no USD rate

        val persons = repository.observePersonsWithBalance("PLN").first()
        val aliceLoaded = persons.single { it.id == alice.id }
        assertEquals(100_000L, aliceLoaded.balanceCents)
        assertTrue(aliceLoaded.unconvertedCurrencies.isEmpty())

        val bobLoaded = persons.single { it.id == bob.id }
        // Not 5000 PLN (no 1:1), and not mistaken for "settled":
        assertEquals(0L, bobLoaded.balanceCents)
        assertEquals(listOf("USD"), bobLoaded.unconvertedCurrencies)
        // The USD debt itself is untouched.
        assertEquals(5_000L, activeSumFor(bob.id))
    }

    @Test
    fun statsSummary_bucketsUnconvertedSeparately() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        repository.insertDebt(debt(alice.id, 10_000L, currency = "EUR"))
        repository.insertDebt(debt(alice.id, 2_000L, currency = "PLN"))

        val stats = repository.getStatsSummary("PLN")

        assertEquals(2_000L, stats.totalActiveCents)
        assertEquals(mapOf("EUR" to 10_000L), stats.unconvertedActiveCentsByCurrency)
        assertTrue(stats.hasUnconvertedAmounts)
    }

    // ── Backup policy & round-trip ────────────────────────────────────

    @Test
    fun app_hasAutoBackupDisabled() {
        val info = context.packageManager.getApplicationInfo(context.packageName, 0)
        assertEquals(
            "allowBackup must stay false so financial data cannot enter " +
                "Android cloud backup (see AndroidManifest / extraction rules)",
            0,
            info.flags and ApplicationInfo.FLAG_ALLOW_BACKUP
        )
    }

    @Test
    fun backup_roundTrip_preservesDebtsAndPayments() = runBlocking {
        val alice = person()
        repository.insertPerson(alice)
        val d = debt(alice.id, 1000L)
        repository.insertDebt(d)
        repository.makePartialPayment(d.id, 300L)

        val sourceService = BackupService(
            database = db,
            personDao = db.personDao(),
            debtDao = db.debtDao(),
            categoryDao = db.categoryDao(),
            paymentDao = db.paymentDao(),
            exchangeRateDao = db.exchangeRateDao()
        )
        val json = sourceService.exportToJson()

        val db2 = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val targetService = BackupService(
                database = db2,
                personDao = db2.personDao(),
                debtDao = db2.debtDao(),
                categoryDao = db2.categoryDao(),
                paymentDao = db2.paymentDao(),
                exchangeRateDao = db2.exchangeRateDao()
            )
            val imported = targetService.importFromJson(json)
            // 1 person + 2 debts (original + remainder) + 1 payment.
            assertEquals(4, imported)
            val restored = db2.debtDao().getByPerson(alice.id)
            assertEquals(2, restored.size)
            assertEquals(700L, restored.filter { !it.isSettled }.sumOf { it.amountCents })
            assertEquals(1, db2.paymentDao().getForPerson(alice.id).size)
            // The remainder link survives the round-trip.
            val payment = db2.paymentDao().getForPerson(alice.id).single()
            assertEquals(
                payment.id,
                restored.single { !it.isSettled }.originPaymentId
            )
        } finally {
            db2.close()
        }
    }

    @Test
    fun backup_importWithOrphanPayment_isRejectedAndDatabaseUnchanged() = runBlocking {
        val alice = PersonEntity(id = "p1", name = "Alice", colorSeed = 1L, createdAt = 1L)
        val orphanPayment = PaymentEntity(
            id = "pay1",
            debtId = "missing-debt",
            personId = "p1",
            amountCents = 100L,
            currency = "PLN",
            timestamp = 1L,
            kind = "FULL"
        )
        val json = Json.encodeToString(
            BackupData(persons = listOf(alice), debts = emptyList(), payments = listOf(orphanPayment))
        )
        val service = BackupService(
            database = db,
            personDao = db.personDao(),
            debtDao = db.debtDao(),
            categoryDao = db.categoryDao(),
            paymentDao = db.paymentDao(),
            exchangeRateDao = db.exchangeRateDao()
        )

        var thrown: Throwable? = null
        try {
            service.importFromJson(json)
        } catch (t: Throwable) {
            thrown = t
        }
        assertNotNull(thrown)
        assertTrue(db.personDao().getAll().isEmpty())
        assertNull(db.paymentDao().getById("pay1"))
    }

    @Test
    fun backup_oldJsonWithoutOriginPaymentId_stillImports() = runBlocking {
        // A backup written by schema v3 (no originPaymentId field) must
        // still decode: the field has a default and unknown/missing keys
        // are tolerated.
        val json = """
            {
              "persons": [{"id":"p1","name":"Alice","colorSeed":1,"createdAt":1}],
              "debts": [{"id":"d1","personId":"p1","amountCents":500,
                         "currency":"PLN","type":"THEY_OWE_ME","description":"old",
                         "timestamp":2,"dueDateMillis":null,"isSettled":false,
                         "categoryId":null}],
              "categories": [], "payments": [], "exchangeRates": []
            }
        """.trimIndent()
        val service = BackupService(
            database = db,
            personDao = db.personDao(),
            debtDao = db.debtDao(),
            categoryDao = db.categoryDao(),
            paymentDao = db.paymentDao(),
            exchangeRateDao = db.exchangeRateDao()
        )

        service.importFromJson(json)

        val stored = db.debtDao().getById("d1")
        assertNotNull(stored)
        assertEquals(500L, stored!!.amountCents)
        assertNull(stored.originPaymentId)
    }

    // Referenced to keep the entity import meaningful for future cases.
    @Suppress("unused")
    private val entityDebtMarker = DebtEntity(personId = "x", amountCents = 1L)
}
