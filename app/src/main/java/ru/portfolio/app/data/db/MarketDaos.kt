package ru.portfolio.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class InstrumentDate(
    val instrumentId: Long,
    val date: Int
)

data class CurrencyDate(
    val currency: String,
    val date: Int
)

@Dao
abstract class InstrumentDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertOrIgnore(entity: InstrumentEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertAll(list: List<InstrumentEntity>): List<Long>

    @Update
    abstract suspend fun update(entity: InstrumentEntity)

    @Query("DELETE FROM instrument WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("SELECT * FROM instrument WHERE id = :id")
    abstract suspend fun getById(id: Long): InstrumentEntity?

    @Query("SELECT * FROM instrument WHERE id = :id")
    abstract fun observeById(id: Long): Flow<InstrumentEntity?>

    @Query("SELECT * FROM instrument WHERE secid = :secid")
    abstract suspend fun getBySecid(secid: String): InstrumentEntity?

    @Query("SELECT * FROM instrument WHERE isin = :isin LIMIT 1")
    abstract suspend fun getByIsin(isin: String): InstrumentEntity?

    @Query("SELECT * FROM instrument WHERE id IN (:ids)")
    abstract suspend fun getByIds(ids: List<Long>): List<InstrumentEntity>

    @Query("SELECT * FROM instrument ORDER BY shortName")
    abstract fun observeAll(): Flow<List<InstrumentEntity>>

    @Query("SELECT * FROM instrument ORDER BY shortName")
    abstract suspend fun getAll(): List<InstrumentEntity>

    @Query("SELECT id FROM instrument WHERE secid = :secid")
    abstract suspend fun findIdBySecid(secid: String): Long?

    @Query("UPDATE instrument SET hidden = :hidden WHERE id = :id")
    abstract suspend fun setHidden(id: Long, hidden: Boolean)

    @Query("DELETE FROM instrument")
    abstract suspend fun deleteAll()

    @Transaction
    open suspend fun upsertBySecid(entity: InstrumentEntity): Long {
        val existing = getBySecid(entity.secid)
        return if (existing == null) {
            insertOrIgnore(entity.copy(id = 0))
        } else {
            update(entity.copy(id = existing.id, hidden = existing.hidden))
            existing.id
        }
    }
}

@Dao
interface QuoteDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: QuoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(list: List<QuoteEntity>)

    @Query("SELECT * FROM quote")
    fun observeAll(): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quote")
    suspend fun getAll(): List<QuoteEntity>

    @Query("SELECT * FROM quote WHERE instrumentId = :instrumentId")
    suspend fun getById(instrumentId: Long): QuoteEntity?

    @Query("SELECT * FROM quote WHERE instrumentId = :instrumentId")
    fun observeById(instrumentId: Long): Flow<QuoteEntity?>

    @Query("SELECT MAX(updatedAt) FROM quote")
    suspend fun lastUpdatedAt(): Long?

    @Query("DELETE FROM quote WHERE instrumentId = :instrumentId")
    suspend fun delete(instrumentId: Long)

    @Query("DELETE FROM quote")
    suspend fun deleteAll()
}

@Dao
interface PriceHistoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(list: List<PriceHistoryEntity>)

    @Query("SELECT * FROM price_history WHERE instrumentId = :instrumentId ORDER BY date")
    suspend fun getSeries(instrumentId: Long): List<PriceHistoryEntity>

    @Query("SELECT * FROM price_history WHERE instrumentId = :instrumentId ORDER BY date")
    fun observeSeries(instrumentId: Long): Flow<List<PriceHistoryEntity>>

    @Query(
        "SELECT * FROM price_history WHERE instrumentId = :instrumentId AND date >= :fromDate ORDER BY date"
    )
    suspend fun getSeriesFrom(instrumentId: Long, fromDate: Int): List<PriceHistoryEntity>

    @Query(
        "SELECT * FROM price_history WHERE instrumentId IN (:ids) AND date >= :fromDate " +
            "ORDER BY instrumentId, date"
    )
    suspend fun getForInstruments(ids: List<Long>, fromDate: Int): List<PriceHistoryEntity>

    @Query("SELECT MAX(date) FROM price_history WHERE instrumentId = :instrumentId")
    suspend fun lastDate(instrumentId: Long): Int?

    @Query("SELECT MIN(date) FROM price_history WHERE instrumentId = :instrumentId")
    suspend fun firstDate(instrumentId: Long): Int?

    @Query("SELECT instrumentId AS instrumentId, MAX(date) AS date FROM price_history GROUP BY instrumentId")
    suspend fun lastDates(): List<InstrumentDate>

    @Query("SELECT instrumentId AS instrumentId, MAX(date) AS date FROM price_history GROUP BY instrumentId")
    fun observeLastDates(): Flow<List<InstrumentDate>>

    @Query("DELETE FROM price_history WHERE instrumentId = :instrumentId")
    suspend fun deleteForInstrument(instrumentId: Long)

    @Query("DELETE FROM price_history")
    suspend fun deleteAll()
}

@Dao
interface FxRateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(list: List<FxRateEntity>)

    @Query("SELECT * FROM fx_rate ORDER BY currency, date")
    suspend fun getAll(): List<FxRateEntity>

    @Query("SELECT * FROM fx_rate ORDER BY currency, date")
    fun observeAll(): Flow<List<FxRateEntity>>

    @Query("SELECT * FROM fx_rate WHERE date >= :fromDate ORDER BY currency, date")
    suspend fun getFrom(fromDate: Int): List<FxRateEntity>

    @Query("SELECT * FROM fx_rate WHERE currency = :currency ORDER BY date")
    suspend fun getByCurrency(currency: String): List<FxRateEntity>

    @Query("SELECT MAX(date) FROM fx_rate WHERE currency = :currency")
    suspend fun lastDate(currency: String): Int?

    @Query("SELECT currency AS currency, MAX(date) AS date FROM fx_rate GROUP BY currency")
    suspend fun lastDates(): List<CurrencyDate>

    @Query("DELETE FROM fx_rate WHERE source = :source")
    suspend fun deleteBySource(source: String)

    @Query("DELETE FROM fx_rate")
    suspend fun deleteAll()
}

@Dao
abstract class DividendDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertAll(list: List<DividendEventEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(entity: DividendEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertAllIgnore(list: List<DividendEventEntity>): List<Long>

    @Query("DELETE FROM dividend_event WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("DELETE FROM dividend_event WHERE instrumentId = :instrumentId AND source = :source")
    abstract suspend fun deleteByInstrumentAndSource(instrumentId: Long, source: String)

    @Query("DELETE FROM dividend_event")
    abstract suspend fun deleteAll()

    @Query("SELECT * FROM dividend_event ORDER BY recordDate, id")
    abstract fun observeAll(): Flow<List<DividendEventEntity>>

    @Query("SELECT * FROM dividend_event ORDER BY recordDate, id")
    abstract suspend fun getAll(): List<DividendEventEntity>

    @Query("SELECT * FROM dividend_event WHERE instrumentId = :instrumentId ORDER BY recordDate")
    abstract suspend fun getByInstrument(instrumentId: Long): List<DividendEventEntity>

    @Query("SELECT * FROM dividend_event WHERE instrumentId = :instrumentId ORDER BY recordDate")
    abstract fun observeByInstrument(instrumentId: Long): Flow<List<DividendEventEntity>>

    @Transaction
    open suspend fun replaceFromSource(
        instrumentId: Long,
        source: String,
        items: List<DividendEventEntity>
    ) {
        deleteByInstrumentAndSource(instrumentId, source)
        insertAllIgnore(items.map { it.copy(id = 0) })
    }
}

@Dao
abstract class BondPaymentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertAll(list: List<BondPaymentEntity>)

    @Query("DELETE FROM bond_payment WHERE instrumentId = :instrumentId")
    abstract suspend fun deleteForInstrument(instrumentId: Long)

    @Query("DELETE FROM bond_payment")
    abstract suspend fun deleteAll()

    @Query("SELECT * FROM bond_payment ORDER BY payDate, id")
    abstract fun observeAll(): Flow<List<BondPaymentEntity>>

    @Query("SELECT * FROM bond_payment ORDER BY payDate, id")
    abstract suspend fun getAll(): List<BondPaymentEntity>

    @Query("SELECT * FROM bond_payment WHERE instrumentId = :instrumentId ORDER BY payDate")
    abstract suspend fun getByInstrument(instrumentId: Long): List<BondPaymentEntity>

    @Query("SELECT * FROM bond_payment WHERE instrumentId = :instrumentId ORDER BY payDate")
    abstract fun observeByInstrument(instrumentId: Long): Flow<List<BondPaymentEntity>>

    @Query("SELECT MAX(payDate) FROM bond_payment WHERE instrumentId = :instrumentId AND isEstimated = 0")
    abstract suspend fun lastConfirmedPayDate(instrumentId: Long): Int?

    @Transaction
    open suspend fun replaceForInstrument(instrumentId: Long, items: List<BondPaymentEntity>) {
        deleteForInstrument(instrumentId)
        upsertAll(items.map { it.copy(id = 0) })
    }
}

@Dao
interface CorporateActionDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: CorporateActionEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<CorporateActionEntity>): List<Long>

    @Query("DELETE FROM corporate_action WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM corporate_action WHERE source = :source")
    suspend fun deleteBySource(source: String)

    @Query("DELETE FROM corporate_action")
    suspend fun deleteAll()

    @Query("SELECT * FROM corporate_action ORDER BY exDate, id")
    fun observeAll(): Flow<List<CorporateActionEntity>>

    @Query("SELECT * FROM corporate_action ORDER BY exDate, id")
    suspend fun getAll(): List<CorporateActionEntity>

    @Query("SELECT * FROM corporate_action WHERE instrumentId = :instrumentId ORDER BY exDate")
    suspend fun getByInstrument(instrumentId: Long): List<CorporateActionEntity>
}

@Dao
interface AliasDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InstrumentAliasEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(list: List<InstrumentAliasEntity>)

    @Query("SELECT * FROM instrument_alias WHERE alias = :alias")
    suspend fun find(alias: String): InstrumentAliasEntity?

    @Query("SELECT * FROM instrument_alias WHERE alias IN (:aliases)")
    suspend fun findAll(aliases: List<String>): List<InstrumentAliasEntity>

    @Query("SELECT * FROM instrument_alias")
    suspend fun getAll(): List<InstrumentAliasEntity>

    @Query("DELETE FROM instrument_alias WHERE instrumentId = :instrumentId")
    suspend fun deleteByInstrument(instrumentId: Long)

    @Query("DELETE FROM instrument_alias")
    suspend fun deleteAll()
}

@Dao
interface SyncStateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE `key` = :key")
    suspend fun get(key: String): SyncStateEntity?

    @Query("SELECT * FROM sync_state")
    suspend fun getAll(): List<SyncStateEntity>

    @Query("SELECT * FROM sync_state")
    fun observeAll(): Flow<List<SyncStateEntity>>

    @Query("DELETE FROM sync_state WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM sync_state")
    suspend fun deleteAll()
}
