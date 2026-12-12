package dev.lciszewski27.whereismymoney.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import dev.lciszewski27.whereismymoney.data.local.entity.DebtEntity
import kotlinx.coroutines.flow.Flow
import java.util.Date

@Dao
interface DebtDao {

    @Query("SELECT * FROM debts ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts WHERE personId = :personId ORDER BY timestamp DESC")
    fun observeByPerson(personId: String): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts ORDER BY timestamp DESC")
    suspend fun getAll(): List<DebtEntity>

    @Query("SELECT * FROM debts WHERE id = :id")
    suspend fun getById(id: String): DebtEntity?

    @Query("SELECT * FROM debts WHERE id = :id")
    fun observeById(id: String): Flow<DebtEntity?>

    @Query("SELECT * FROM debts WHERE type = :type AND isSettled = 0 ORDER BY timestamp DESC")
    fun observeByType(type: String): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts WHERE isSettled = 0 ORDER BY timestamp DESC")
    fun observeActive(): Flow<List<DebtEntity>>

    @Query("SELECT SUM(amountCents) FROM debts WHERE type = 'THEY_OWE_ME' AND isSettled = 0")
    fun observeTotalReceivablesCents(): Flow<Long?>

    @Query("SELECT SUM(amountCents) FROM debts WHERE type = 'I_OWE_THEM' AND isSettled = 0")
    fun observeTotalPayablesCents(): Flow<Long?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(debt: DebtEntity)

    @Update
    suspend fun update(debt: DebtEntity)

    @Delete
    suspend fun delete(debt: DebtEntity)

    @Query("DELETE FROM debts WHERE id = :id")
    suspend fun deleteById(id: String)

    // NOTE: there is deliberately no bulk "settle all" UPDATE here. Settling
    // writes both the debt rows and their payment-ledger rows, so it lives in
    // DebtRepositoryImpl inside a single Room transaction; a bare bulk UPDATE
    // (the previous implementation) could mark debts settled with no payment
    // rows if the process died between the two steps.

    @Query("SELECT * FROM debts WHERE personId = :personId ORDER BY timestamp DESC")
    suspend fun getByPerson(personId: String): List<DebtEntity>

    @Query("SELECT * FROM debts WHERE personId = :personId AND isSettled = 0 ORDER BY timestamp DESC")
    suspend fun getActiveByPerson(personId: String): List<DebtEntity>

    /** The remainder debt spawned by partial payment [paymentId], if any. */
    @Query("SELECT * FROM debts WHERE originPaymentId = :paymentId LIMIT 1")
    suspend fun getByOriginPaymentId(paymentId: String): DebtEntity?

    @Query("SELECT COUNT(*) FROM debts WHERE personId = :personId AND isSettled = 0")
    suspend fun countActiveForPerson(personId: String): Int

    @Query("SELECT DISTINCT currency FROM debts WHERE isSettled = 0")
    fun observeActiveCurrencies(): Flow<List<String>>

    @Query("SELECT DISTINCT currency FROM debts WHERE isSettled = 0")
    suspend fun getActiveCurrencies(): List<String>

    // ── Stats Queries ────────────────────────────────────────────────

    /** All debts sorted by timestamp (ascending) for time-series stats. */
    @Query("SELECT * FROM debts ORDER BY timestamp ASC")
    fun observeAllAscending(): Flow<List<DebtEntity>>

    /** All debts ever created (including settled) for comprehensive stats. */
    @Query("SELECT * FROM debts")
    suspend fun getAllIncludingSettled(): List<DebtEntity>

    /** Count of debts per category. */
    /** Clears a deleted category's id from its debts, so no dangling id remains. */
    @Query("UPDATE debts SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun clearCategory(categoryId: String)

    @Query("SELECT categoryId, COUNT(*) AS count FROM debts WHERE isSettled = 0 GROUP BY categoryId")
    fun observeActiveCountByCategory(): Flow<List<CategoryCount>>

    /** Total cents per category for active debts. */
    @Query("SELECT categoryId, SUM(amountCents) AS totalCents FROM debts WHERE isSettled = 0 GROUP BY categoryId")
    fun observeActiveTotalByCategory(): Flow<List<CategoryTotal>>
}

data class CategoryCount(
    val categoryId: String?,
    val count: Int
)

data class CategoryTotal(
    val categoryId: String?,
    val totalCents: Long
)