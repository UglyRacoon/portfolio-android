package ru.portfolio.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PortfolioDao {

    @Insert
    suspend fun insert(entity: PortfolioEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<PortfolioEntity>): List<Long>

    @Update
    suspend fun update(entity: PortfolioEntity)

    @Query("DELETE FROM portfolio WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM portfolio")
    suspend fun deleteAll()

    @Query("SELECT * FROM portfolio ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<PortfolioEntity>>

    @Query("SELECT * FROM portfolio ORDER BY sortOrder, id")
    suspend fun getAll(): List<PortfolioEntity>

    @Query("SELECT * FROM portfolio WHERE id = :id")
    suspend fun getById(id: Long): PortfolioEntity?

    @Query("SELECT * FROM portfolio WHERE id = :id")
    fun observeById(id: Long): Flow<PortfolioEntity?>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM portfolio")
    suspend fun maxSortOrder(): Int

    @Query("SELECT COUNT(*) FROM portfolio")
    suspend fun count(): Int
}

@Dao
interface AccountDao {

    @Insert
    suspend fun insert(entity: AccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<AccountEntity>): List<Long>

    @Update
    suspend fun update(entity: AccountEntity)

    @Query("DELETE FROM account WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM account ORDER BY portfolioId, id")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM account WHERE portfolioId = :portfolioId ORDER BY id")
    fun observeByPortfolio(portfolioId: Long): Flow<List<AccountEntity>>

    @Query("SELECT * FROM account ORDER BY portfolioId, id")
    suspend fun getAll(): List<AccountEntity>

    @Query("SELECT * FROM account WHERE portfolioId = :portfolioId ORDER BY id")
    suspend fun getByPortfolio(portfolioId: Long): List<AccountEntity>

    @Query("SELECT * FROM account WHERE id = :id")
    suspend fun getById(id: Long): AccountEntity?

    @Query("SELECT * FROM account WHERE externalId = :externalId AND broker = :broker LIMIT 1")
    suspend fun findByExternalId(externalId: String, broker: String): AccountEntity?

    @Query("SELECT COUNT(*) FROM account WHERE portfolioId = :portfolioId")
    suspend fun countByPortfolio(portfolioId: Long): Int
}

@Dao
interface OperationDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: OperationEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<OperationEntity>): List<Long>

    @Update
    suspend fun update(entity: OperationEntity)

    @Query("DELETE FROM operation WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM operation WHERE transferGroup = :group")
    suspend fun deleteByTransferGroup(group: String): Int

    @Query("DELETE FROM operation WHERE batchId = :batchId")
    suspend fun deleteByBatch(batchId: Long): Int

    @Query("DELETE FROM operation")
    suspend fun deleteAll()

    @Query("SELECT * FROM operation WHERE id = :id")
    suspend fun getById(id: Long): OperationEntity?

    @Query("SELECT * FROM operation WHERE transferGroup = :group ORDER BY id")
    suspend fun getByTransferGroup(group: String): List<OperationEntity>

    @Query("SELECT * FROM operation ORDER BY tradeDate, ts, id")
    fun observeAll(): Flow<List<OperationEntity>>

    @Query("SELECT * FROM operation ORDER BY tradeDate, ts, id")
    suspend fun getAll(): List<OperationEntity>

    @Query(
        "SELECT o.* FROM operation o INNER JOIN account a ON a.id = o.accountId " +
            "WHERE a.portfolioId = :portfolioId ORDER BY o.tradeDate, o.ts, o.id"
    )
    fun observeByPortfolio(portfolioId: Long): Flow<List<OperationEntity>>

    @Query(
        "SELECT o.* FROM operation o INNER JOIN account a ON a.id = o.accountId " +
            "WHERE a.portfolioId = :portfolioId ORDER BY o.tradeDate, o.ts, o.id"
    )
    suspend fun getByPortfolio(portfolioId: Long): List<OperationEntity>

    @Query("SELECT * FROM operation WHERE accountId = :accountId ORDER BY tradeDate, ts, id")
    fun observeByAccount(accountId: Long): Flow<List<OperationEntity>>

    @Query("SELECT * FROM operation WHERE accountId = :accountId ORDER BY tradeDate, ts, id")
    suspend fun getByAccount(accountId: Long): List<OperationEntity>

    @Query("SELECT * FROM operation WHERE instrumentId = :instrumentId ORDER BY tradeDate, ts, id")
    fun observeByInstrument(instrumentId: Long): Flow<List<OperationEntity>>

    @Query("SELECT fingerprint FROM operation WHERE fingerprint IN (:fingerprints)")
    suspend fun findExistingFingerprints(fingerprints: List<String>): List<String>

    @Query("SELECT externalId FROM operation WHERE accountId = :accountId AND externalId IN (:externalIds)")
    suspend fun findExistingExternalIds(accountId: Long, externalIds: List<String>): List<String>

    @Query("SELECT COUNT(*) FROM operation WHERE accountId = :accountId")
    suspend fun countByAccount(accountId: Long): Int

    @Query("SELECT COUNT(*) FROM operation WHERE batchId = :batchId")
    suspend fun countByBatch(batchId: Long): Int

    @Query("SELECT DISTINCT instrumentId FROM operation WHERE instrumentId IS NOT NULL")
    suspend fun usedInstrumentIds(): List<Long>

    @Query("SELECT DISTINCT instrumentId FROM operation WHERE instrumentId IS NOT NULL")
    fun observeUsedInstrumentIds(): Flow<List<Long>>

    @Query("SELECT EXISTS(SELECT 1 FROM operation WHERE instrumentId = :instrumentId)")
    suspend fun isInstrumentUsed(instrumentId: Long): Boolean

    @Query("SELECT MIN(tradeDate) FROM operation")
    suspend fun firstTradeDate(): Int?

    @Query("UPDATE operation SET instrumentId = :toId WHERE instrumentId = :fromId")
    suspend fun reassignInstrument(fromId: Long, toId: Long): Int
}

@Dao
interface GoalDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: GoalEntity)

    @Query("SELECT * FROM goal WHERE portfolioId = :portfolioId")
    fun observe(portfolioId: Long): Flow<GoalEntity?>

    @Query("SELECT * FROM goal WHERE portfolioId = :portfolioId")
    suspend fun get(portfolioId: Long): GoalEntity?

    @Query("SELECT * FROM goal")
    suspend fun getAll(): List<GoalEntity>

    @Query("DELETE FROM goal WHERE portfolioId = :portfolioId")
    suspend fun delete(portfolioId: Long)

    @Query("DELETE FROM goal")
    suspend fun deleteAll()
}

@Dao
interface SnapshotDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(list: List<DailySnapshotEntity>)

    @Query("SELECT * FROM daily_snapshot WHERE portfolioId = :portfolioId ORDER BY date")
    suspend fun getFor(portfolioId: Long): List<DailySnapshotEntity>

    @Query("SELECT * FROM daily_snapshot WHERE portfolioId = :portfolioId ORDER BY date")
    fun observeFor(portfolioId: Long): Flow<List<DailySnapshotEntity>>

    @Query("SELECT MAX(date) FROM daily_snapshot WHERE portfolioId = :portfolioId")
    suspend fun lastDate(portfolioId: Long): Int?

    @Query("DELETE FROM daily_snapshot WHERE portfolioId = :portfolioId")
    suspend fun deleteFor(portfolioId: Long)

    @Query("DELETE FROM daily_snapshot WHERE portfolioId = :portfolioId AND date >= :fromDate")
    suspend fun deleteFrom(portfolioId: Long, fromDate: Int)

    @Query("DELETE FROM daily_snapshot")
    suspend fun deleteAll()
}

@Dao
interface ImportBatchDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ImportBatchEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<ImportBatchEntity>): List<Long>

    @Query("UPDATE import_batch SET rowsImported = :rowsImported WHERE id = :id")
    suspend fun updateImported(id: Long, rowsImported: Int)

    @Query("SELECT * FROM import_batch ORDER BY importedAt DESC, id DESC")
    fun observeAll(): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_batch ORDER BY importedAt DESC, id DESC")
    suspend fun getAll(): List<ImportBatchEntity>

    @Query("SELECT * FROM import_batch WHERE id = :id")
    suspend fun getById(id: Long): ImportBatchEntity?

    @Query("SELECT * FROM import_batch WHERE fileHash = :fileHash AND accountId = :accountId LIMIT 1")
    suspend fun findByHash(fileHash: String, accountId: Long): ImportBatchEntity?

    @Query("DELETE FROM import_batch WHERE id = :id")
    suspend fun delete(id: Long)
}
