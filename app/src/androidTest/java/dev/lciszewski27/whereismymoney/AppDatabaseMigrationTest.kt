package dev.lciszewski27.whereismymoney

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.lciszewski27.whereismymoney.data.local.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Verifies the 3→4 migration on a database file laid out exactly like a
 * real schema-v3 install (tables as created by MIGRATION_1_2/MIGRATION_2_3
 * and the v3 entities): existing debts must survive untouched, with the new
 * `originPaymentId` column present and NULL for pre-existing rows.
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {

    private fun createV3Database(context: Context, name: String): File {
        val file = context.getDatabasePath(name)
        listOf(file, File(file.path + "-wal"), File(file.path + "-shm"), File(file.path + "-journal"))
            .forEach { if (it.exists()) it.delete() }
        file.parentFile?.mkdirs()

        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        db.use {
            it.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `persons` (
                    `id` TEXT NOT NULL PRIMARY KEY,
                    `name` TEXT NOT NULL,
                    `colorSeed` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            it.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `debts` (
                    `id` TEXT NOT NULL PRIMARY KEY,
                    `personId` TEXT NOT NULL,
                    `amountCents` INTEGER NOT NULL,
                    `currency` TEXT NOT NULL,
                    `type` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `timestamp` INTEGER NOT NULL,
                    `dueDateMillis` INTEGER,
                    `isSettled` INTEGER NOT NULL,
                    `categoryId` TEXT,
                    FOREIGN KEY(`personId`) REFERENCES `persons`(`id`) ON DELETE CASCADE
                )
                """.trimIndent()
            )
            it.execSQL("CREATE INDEX IF NOT EXISTS `index_debts_personId` ON `debts` (`personId`)")
            it.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `categories` (
                    `id` TEXT NOT NULL PRIMARY KEY,
                    `name` TEXT NOT NULL,
                    `colorSeed` INTEGER NOT NULL DEFAULT 0,
                    `createdAt` INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            it.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `payments` (
                    `id` TEXT NOT NULL PRIMARY KEY,
                    `debtId` TEXT NOT NULL,
                    `personId` TEXT NOT NULL,
                    `amountCents` INTEGER NOT NULL DEFAULT 0,
                    `currency` TEXT NOT NULL DEFAULT 'PLN',
                    `timestamp` INTEGER NOT NULL DEFAULT 0,
                    `kind` TEXT NOT NULL DEFAULT 'PARTIAL',
                    FOREIGN KEY(`debtId`) REFERENCES `debts`(`id`) ON DELETE CASCADE,
                    FOREIGN KEY(`personId`) REFERENCES `persons`(`id`) ON DELETE CASCADE
                )
                """.trimIndent()
            )
            it.execSQL("CREATE INDEX IF NOT EXISTS `index_payments_debtId` ON `payments` (`debtId`)")
            it.execSQL("CREATE INDEX IF NOT EXISTS `index_payments_personId` ON `payments` (`personId`)")
            it.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `exchange_rates` (
                    `fromCurrency` TEXT NOT NULL,
                    `toCurrency` TEXT NOT NULL,
                    `rate` REAL NOT NULL DEFAULT 1.0,
                    `updatedAt` INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(`fromCurrency`, `toCurrency`)
                )
                """.trimIndent()
            )

            it.execSQL("INSERT INTO persons (id, name, colorSeed, createdAt) VALUES ('p1', 'Alice', 7, 100)")
            it.execSQL(
                "INSERT INTO debts (id, personId, amountCents, currency, type, description, " +
                    "timestamp, dueDateMillis, isSettled, categoryId) VALUES " +
                    "('d1', 'p1', 12345, 'EUR', 'THEY_OWE_ME', 'Dinner', 200, NULL, 0, NULL), " +
                    "('d2', 'p1', 500, 'PLN', 'I_OWE_THEM', 'Books', 300, NULL, 1, NULL)"
            )
            it.execSQL(
                "INSERT INTO payments (id, debtId, personId, amountCents, currency, timestamp, kind) " +
                    "VALUES ('pay1', 'd2', 'p1', 500, 'PLN', 400, 'FULL')"
            )
            it.version = 3
        }
        return file
    }

    @Test
    fun migration3To4_preservesExistingDebtsAndPayments() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-3to4-test.db"
        createV3Database(context, name)

        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .allowMainThreadQueries()
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4
            )
            .build()
        try {
            val debts = db.debtDao().getByPerson("p1")
            assertEquals(2, debts.size)

            val d1 = debts.single { it.id == "d1" }
            assertEquals(12345L, d1.amountCents)
            assertEquals("EUR", d1.currency)
            assertFalse(d1.isSettled)
            assertNull("pre-v4 rows have no origin link", d1.originPaymentId)

            val d2 = debts.single { it.id == "d2" }
            assertTrue(d2.isSettled)
            assertEquals(500L, d2.amountCents)

            val payments = db.paymentDao().getForPerson("p1")
            assertEquals(1, payments.size)
            assertEquals(500L, payments[0].amountCents)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun schemaV4_hasOriginPaymentIdColumn() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            // Inserting a linked remainder is the v4 shape in action.
            db.personDao().insert(
                dev.lciszewski27.whereismymoney.data.local.entity.PersonEntity(
                    id = "p1", name = "Alice", colorSeed = 1L, createdAt = 1L
                )
            )
            db.debtDao().insert(
                dev.lciszewski27.whereismymoney.data.local.entity.DebtEntity(
                    id = "d1", personId = "p1", amountCents = 700L,
                    currency = "PLN", type = "THEY_OWE_ME", description = "rem",
                    timestamp = 5L, isSettled = false, originPaymentId = "pay-xyz"
                )
            )
            val stored = db.debtDao().getById("d1")
            assertNotNull(stored)
            assertEquals("pay-xyz", stored!!.originPaymentId)
        } finally {
            db.close()
        }
    }
}
