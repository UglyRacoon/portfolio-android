package ru.portfolio.app.data.importer

import ru.portfolio.app.domain.calc.*
import ru.portfolio.app.domain.model.*
import java.math.BigDecimal
import kotlin.math.abs

enum class ImportSource(val label: String) {
    SBER_XLSX("СберИнвестиции, XLSX"),
    TINKOFF_PDF("Тинькофф Инвестиции, PDF"),
    GENERIC_XLSX("XLSX, ручной маппинг"),
    SNOWBALL_CSV("Snowball, CSV"),
    SBER_HTML("СберИнвестиции, HTML")
}

enum class RowStatus(val label: String) {
    OK("OK"),
    DUPLICATE("Дубликат"),
    WARNING("Предупреждение"),
    ERROR("Ошибка")
}

enum class ImportField(val label: String, val required: Boolean = false) {
    DATE("Дата", true),
    TIME("Время"),
    SETTLE_DATE("Дата расчётов"),
    TYPE("Тип операции"),
    TICKER("Тикер"),
    ISIN("ISIN"),
    NAME("Наименование"),
    QTY("Количество"),
    PRICE("Цена"),
    AMOUNT("Сумма"),
    ACCRUED("НКД"),
    FEE("Комиссия"),
    TAX("Налог"),
    CURRENCY("Валюта"),
    EXTERNAL_ID("Номер сделки"),
    NOTE("Комментарий")
}

data class RawTable(val sheet: String, val rows: List<List<String>>)

/** Колонки блока таблицы: индексы столбцов (с нуля), строка заголовка, конец данных (исключая). */
data class ColumnMapping(
    val sheet: String,
    val headerRow: Int,
    val columns: Map<ImportField, Int>,
    val endRow: Int = Int.MAX_VALUE,
    val defaultType: OperationType? = null,
    val defaultCurrency: String = "RUB",
    val priceIsPercent: Boolean = false
) {
    val isUsable: Boolean
        get() = ImportField.DATE in columns &&
            (ImportField.TYPE in columns || defaultType != null || (ImportField.QTY in columns && ImportField.PRICE in columns))
}

/**
 * Строка, разобранная из отчёта. Суммы положительные, знак задаёт тип операции.
 * amountMinor: сумма без НКД и комиссий (для сделок), брутто (для выплат).
 */
data class ParsedRow(
    val index: Int,
    val source: String,
    val date: Int?,
    val secondsOfDay: Int? = null,
    val settleDate: Int? = null,
    val type: OperationType?,
    val ticker: String? = null,
    val isin: String? = null,
    val name: String? = null,
    val qty: BigDecimal? = null,
    val price: BigDecimal? = null,
    val priceIsPercent: Boolean = false,
    val amountMinor: Long? = null,
    val accruedMinor: Long = 0L,
    val feeMinor: Long = 0L,
    val taxMinor: Long = 0L,
    val currency: String = "RUB",
    val externalId: String? = null,
    val note: String? = null,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

data class ParsedDocument(
    val source: ImportSource,
    val broker: Broker,
    val accountExternalId: String?,
    val accountName: String?,
    val periodFrom: Int?,
    val periodTo: Int?,
    val rows: List<ParsedRow>,
    val notes: List<String> = emptyList(),
    val tables: List<RawTable> = emptyList(),
    val mappings: List<ColumnMapping> = emptyList(),
    val needsMapping: Boolean = false
)

data class PreviewRow(
    val row: ParsedRow,
    val instrumentId: Long?,
    val instrumentLabel: String?,
    val via: String?,
    val externalId: String?,
    val fingerprint: String?,
    val duplicate: Boolean,
    val errors: List<String>,
    val warnings: List<String>,
    val included: Boolean
) {
    val status: RowStatus
        get() = when {
            errors.isNotEmpty() -> RowStatus.ERROR
            duplicate -> RowStatus.DUPLICATE
            warnings.isNotEmpty() -> RowStatus.WARNING
            else -> RowStatus.OK
        }
    val importable: Boolean get() = status == RowStatus.OK || status == RowStatus.WARNING
}

data class ImportPreview(
    val doc: ParsedDocument,
    val fileName: String,
    val fileHash: String,
    val accountId: Long,
    val rows: List<PreviewRow>,
    val alreadyImported: Boolean
) {
    fun count(status: RowStatus): Int = rows.count { it.status == status }
    val selected: Int get() = rows.count { it.included && it.importable }
}

data class ImportResult(val batchId: Long, val imported: Int, val skipped: Int)

fun ParsedRow.needsInstrument(): Boolean = when (type) {
    OperationType.BUY, OperationType.SELL, OperationType.DIVIDEND, OperationType.COUPON,
    OperationType.AMORTIZATION, OperationType.REDEMPTION, OperationType.WRITE_OFF -> true
    OperationType.TRANSFER_IN, OperationType.TRANSFER_OUT -> ticker != null || isin != null
    else -> false
}

fun ParsedRow.effectiveAmountMinor(): Long? {
    amountMinor?.let { return abs(it) }
    val q = qty
    val p = price
    if (q != null && p != null && !priceIsPercent) return Parse.minor(q.abs().multiply(p.abs()))
    return null
}
