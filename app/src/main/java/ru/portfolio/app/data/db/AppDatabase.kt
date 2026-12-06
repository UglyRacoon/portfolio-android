package ru.portfolio.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.withTransaction

@Database(
    entities = [
        PortfolioEntity::class,
        AccountEntity::class,
        InstrumentEntity::class,
        OperationEntity::class,
        CorporateActionEntity::class,
        QuoteEntity::class,
        PriceHistoryEntity::class,
        FxRateEntity::class,
        DividendEventEntity::class,
        BondPaymentEntity::class,
        DailySnapshotEntity::class,
        GoalEntity::class,
        ImportBatchEntity::class,
        InstrumentAliasEntity::class,
        SyncStateEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun portfolioDao(): PortfolioDao
    abstract fun accountDao(): AccountDao
    abstract fun operationDao(): OperationDao
    abstract fun goalDao(): GoalDao
    abstract fun snapshotDao(): SnapshotDao
    abstract fun importBatchDao(): ImportBatchDao

    abstract fun instrumentDao(): InstrumentDao
    abstract fun quoteDao(): QuoteDao
    abstract fun priceHistoryDao(): PriceHistoryDao
    abstract fun fxRateDao(): FxRateDao
    abstract fun dividendDao(): DividendDao
    abstract fun bondPaymentDao(): BondPaymentDao
    abstract fun corporateActionDao(): CorporateActionDao
    abstract fun aliasDao(): AliasDao
    abstract fun syncStateDao(): SyncStateDao

    suspend fun rollbackImport(batchId: Long): Int {
        return withTransaction {
            val removed = operationDao().deleteByBatch(batchId)
            importBatchDao().delete(batchId)
            removed
        }
    }

    suspend fun wipeUserData() {
        withTransaction {
            operationDao().deleteAll()
            snapshotDao().deleteAll()
            goalDao().deleteAll()
            portfolioDao().deleteAll()
            aliasDao().deleteAll()
        }
    }

    suspend fun wipeMarketCache() {
        withTransaction {
            quoteDao().deleteAll()
            priceHistoryDao().deleteAll()
            fxRateDao().deleteAll()
            dividendDao().deleteAll()
            bondPaymentDao().deleteAll()
            snapshotDao().deleteAll()
            syncStateDao().deleteAll()
        }
    }

    companion object {
        const val NAME = "portfolio.db"

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME).build()
    }
}
