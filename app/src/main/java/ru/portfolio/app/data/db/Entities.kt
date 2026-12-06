package ru.portfolio.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal

@Entity(tableName = "portfolio")
data class PortfolioEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val baseCurrency: String = "RUB",
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    val createdAt: Long = 0
)

@Entity(
    tableName = "account",
    foreignKeys = [
        ForeignKey(
            entity = PortfolioEntity::class,
            parentColumns = ["id"],
            childColumns = ["portfolioId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["portfolioId"])]
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val portfolioId: Long,
    val name: String,
    val broker: String,
    val kind: String,
    val externalId: String? = null,
    val openedAt: Int? = null
)

@Entity(
    tableName = "instrument",
    indices = [
        Index(value = ["secid"], unique = true),
        Index(value = ["isin"])
    ]
)
data class InstrumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val secid: String,
    val isin: String? = null,
    val name: String,
    val shortName: String,
    val assetClass: String,
    val board: String,
    val currency: String,
    val lotSize: Int = 1,
    val faceValue: BigDecimal? = null,
    val initialFace: BigDecimal? = null,
    val couponPeriod: Int? = null,
    val matDate: Int? = null,
    val offerDate: Int? = null,
    val sector: String? = null,
    val hidden: Boolean = false
)

@Entity(
    tableName = "operation",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = InstrumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["instrumentId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["accountId", "tradeDate"]),
        Index(value = ["instrumentId"]),
        Index(value = ["accountId", "externalId"], unique = true),
        Index(value = ["fingerprint"], unique = true)
    ]
)
data class OperationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val instrumentId: Long? = null,
    val type: String,
    val tradeDate: Int,
    val settleDate: Int? = null,
    val ts: Long,
    val qty: BigDecimal? = null,
    val price: BigDecimal? = null,
    val amountMinor: Long = 0,
    val accruedMinor: Long = 0,
    val feeMinor: Long = 0,
    val taxMinor: Long = 0,
    val currency: String,
    val ratioNum: Int? = null,
    val ratioDen: Int? = null,
    val transferGroup: String? = null,
    val externalId: String? = null,
    val fingerprint: String,
    val batchId: Long? = null,
    val source: String,
    val note: String? = null
)

@Entity(
    tableName = "corporate_action",
    foreignKeys = [
        ForeignKey(
            entity = InstrumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["instrumentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["instrumentId", "exDate", "type"], unique = true)]
)
data class CorporateActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val instrumentId: Long,
    val exDate: Int,
    val type: String,
    val num: Int,
    val den: Int,
    val newInstrumentId: Long? = null,
    val source: String
)

@Entity(tableName = "quote")
data class QuoteEntity(
    @PrimaryKey val instrumentId: Long,
    val last: BigDecimal? = null,
    val prevClose: BigDecimal? = null,
    val accruedPerUnit: BigDecimal? = null,
    val yieldPct: Double? = null,
    val tradeTime: Long? = null,
    val updatedAt: Long,
    val source: String
)

@Entity(
    tableName = "price_history",
    primaryKeys = ["instrumentId", "date"]
)
data class PriceHistoryEntity(
    val instrumentId: Long,
    val date: Int,
    val close: Double
)

@Entity(
    tableName = "fx_rate",
    primaryKeys = ["currency", "date"]
)
data class FxRateEntity(
    val currency: String,
    val date: Int,
    val rate: BigDecimal,
    val source: String
)

@Entity(
    tableName = "dividend_event",
    foreignKeys = [
        ForeignKey(
            entity = InstrumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["instrumentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["instrumentId", "recordDate"], unique = true)]
)
data class DividendEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val instrumentId: Long,
    val recordDate: Int,
    val payDate: Int? = null,
    val perShare: BigDecimal,
    val currency: String,
    val status: String,
    val source: String
)

@Entity(
    tableName = "bond_payment",
    foreignKeys = [
        ForeignKey(
            entity = InstrumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["instrumentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["instrumentId", "kind", "payDate"], unique = true)]
)
data class BondPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val instrumentId: Long,
    val kind: String,
    val payDate: Int,
    val recordDate: Int? = null,
    val perBond: BigDecimal,
    val currency: String,
    val faceAfter: BigDecimal? = null,
    val isEstimated: Boolean = false
)

@Entity(
    tableName = "daily_snapshot",
    primaryKeys = ["portfolioId", "date"],
    foreignKeys = [
        ForeignKey(
            entity = PortfolioEntity::class,
            parentColumns = ["id"],
            childColumns = ["portfolioId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class DailySnapshotEntity(
    val portfolioId: Long,
    val date: Int,
    val valueMinor: Long,
    val flowMinor: Long
)

@Entity(
    tableName = "goal",
    foreignKeys = [
        ForeignKey(
            entity = PortfolioEntity::class,
            parentColumns = ["id"],
            childColumns = ["portfolioId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class GoalEntity(
    @PrimaryKey val portfolioId: Long,
    val targetType: String,
    val targetMinor: Long,
    val targetDate: Int? = null,
    val monthlyContribMinor: Long = 0,
    val contribGrowthPct: Double = 0.0,
    val returnPct: Double = 0.0,
    val inflationPct: Double = 0.0,
    val reinvest: Boolean = true
)

@Entity(
    tableName = "import_batch",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["fileHash", "accountId"], unique = true),
        Index(value = ["accountId"])
    ]
)
data class ImportBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val broker: String,
    val fileName: String,
    val fileHash: String,
    val accountId: Long,
    val importedAt: Long,
    val rowsTotal: Int,
    val rowsImported: Int
)

@Entity(
    tableName = "instrument_alias",
    foreignKeys = [
        ForeignKey(
            entity = InstrumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["instrumentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["instrumentId"])]
)
data class InstrumentAliasEntity(
    @PrimaryKey val alias: String,
    val instrumentId: Long
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: String,
    val lastOkAt: Long? = null,
    val lastError: String? = null
)
