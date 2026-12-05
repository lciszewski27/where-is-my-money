package dev.lciszewski27.whereismymoney.data.local

import android.content.Context
import android.net.Uri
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.room.withTransaction
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 100% offline JSON backup/restore for the local Room data.
 */
@Serializable
data class BackupData(
    val persons: List<PersonEntity>,
    val debts: List<DebtEntity>,
    val categories: List<CategoryEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val exchangeRates: List<ExchangeRateEntity> = emptyList()
)

class BackupService(
    private val database: AppDatabase,
    private val personDao: PersonDao,
    private val debtDao: DebtDao,
    private val categoryDao: CategoryDao,
    private val paymentDao: PaymentDao,
    private val exchangeRateDao: ExchangeRateDao
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    suspend fun exportToJson(): String = withContext(Dispatchers.IO) {
        val persons = personDao.getAll()
        val debts = debtDao.getAll()
        val categories = categoryDao.getAll()
        val payments = paymentDao.getAll()
        val exchangeRates = exchangeRateDao.getAll()
        json.encodeToString(BackupData(persons, debts, categories, payments, exchangeRates))
    }

    /**
     * Import a backup atomically.
     *
     * The inserts run in a single Room transaction, so a malformed row can no
     * longer leave the database half-imported (previously the persons/debts
     * already committed while a later payment failed). Referential integrity
     * is validated up front for the same reason: a payment pointing at a debt
     * that is not in the file aborts the whole import with a clear message
     * instead of a raw FOREIGN KEY constraint error.
     */
    suspend fun importFromJson(jsonString: String): Int = withContext(Dispatchers.IO) {
        val backup = json.decodeFromString<BackupData>(jsonString)

        val personIds = backup.persons.mapTo(mutableSetOf()) { it.id }
        val debtIds = backup.debts.mapTo(mutableSetOf()) { it.id }
        val orphanDebt = backup.debts.firstOrNull { it.personId !in personIds }
        require(orphanDebt == null) {
            "Backup is inconsistent: debt ${orphanDebt?.id} references a person missing from the file"
        }
        val orphanPayment = backup.payments.firstOrNull {
            it.debtId !in debtIds || it.personId !in personIds
        }
        require(orphanPayment == null) {
            "Backup is inconsistent: payment ${orphanPayment?.id} references a debt or person missing from the file"
        }

        database.withTransaction {
            var count = 0
            for (person in backup.persons) {
                personDao.insert(person)
                count++
            }
            for (debt in backup.debts) {
                debtDao.insert(debt)
                count++
            }
            for (category in backup.categories) {
                categoryDao.insert(category)
                count++
            }
            // Payments reference debts/persons, so they must come after.
            for (payment in backup.payments) {
                paymentDao.insert(payment)
                count++
            }
            for (rate in backup.exchangeRates) {
                exchangeRateDao.upsert(rate)
                count++
            }
            count
        }
    }

    suspend fun exportToUri(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val jsonString = exportToJson()
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(jsonString.toByteArray())
            out.flush()
        }
    }
}