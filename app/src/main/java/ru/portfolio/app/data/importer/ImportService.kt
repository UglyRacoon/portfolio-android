package ru.portfolio.app.data.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.portfolio.app.data.db.*
import ru.portfolio.app.data.repo.PortfolioRepository
import ru.portfolio.app.domain.calc.*
import ru.portfolio.app.domain.model.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max

/**
 * Общий конвейер импорта: разбор XLSX, сопоставление инструментов, проверка и дубликаты, запись пакета.
 * PDF-парсер (порция 10) отдаёт тот же ParsedDocument и использует preview/commit без изменений.
 */
class ImportService(
    private val db: AppDatabase,
    private val portfolios: PortfolioRepository,
    remoteResolver: (suspend (String) -> Long?)? = null,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val matcher = ImportMatcher(db, remoteResolver)

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    suspend fun parseXlsx(bytes: ByteArray): ParsedDocument = withContext(Dispatchers.Default) {
        SberXlsxParser.parse(XlsxReader.read(bytes))
    }

    /** Определяет формат по содержимому, а не только по расширению. */
    suspend fun parseAny(name: String, bytes: ByteArray): ParsedDocument = withContext(Dispatchers.Default) {
        val head = String(bytes.copyOfRange(0, minOf(bytes.size, 512)), Charsets.ISO_8859_1).lowercase()
        when {
            head.startsWith("pk") -> SberXlsxParser.parse(XlsxReader.read(bytes))
            head.startsWith("%pdf") -> TinkoffPdfParser.parse(bytes)
            head.contains("<html") || head.contains("<table") || head.contains("<!doctype html") ->
                SberHtmlParser.parse(bytes)
            name.endsWith(".csv", true) || head.contains("event,date,symbol") ->
                SnowballCsvParser.parse(bytes)
            name.endsWith(".html", true) || name.endsWith(".htm", true) -> SberHtmlParser.parse(bytes)
            else -> SberXlsxParser.parse(XlsxReader.read(bytes))
        }
    }

    suspend fun applyMapping(doc: ParsedDocument, mapping: ColumnMapping): ParsedDocument =
        withContext(Dispatchers.Default) { SberXlsxParser.applyMapping(doc.tables, mapping) }

    suspend fun preview(
        doc: ParsedDocument,
        fileName: String,
        fileHash: String,
        accountId: Long,
        online: Boolean = false
    ): ImportPreview = withContext(Dispatchers.IO) {
        val matches = matcher.resolve(doc.rows, online)
        val today = today()
        val counters = HashMap<String, Int>()
        val extCounters = HashMap<String, Int>()

        class Draft(val row: ParsedRow, val match: Match, val ext: String?, val fp: String?)

        val drafts = doc.rows.mapIndexed { i, r ->
            val date = r.date
            val type = r.type
            val fp = if (date != null && type != null) {
                // Ключ по сопоставленному инструменту: один и тот же бумага из разных отчётов даёт один отпечаток
                val key = ImportDedup.instrumentKey(matches[i].instrumentId, r)
                val amount = r.effectiveAmountMinor() ?: 0L
                val sig = "$date|${type.name}|$key|${r.qty}|${r.price}|$amount"
                val n = counters[sig] ?: 0
                counters[sig] = n + 1
                RowFingerprint.compute(accountId, date, type, key, r.qty, r.price, amount, n)
            } else null
            val ext = r.externalId?.let { id ->
                val c = extCounters[id] ?: 0
                extCounters[id] = c + 1
                if (c == 0) id else "$id#${c + 1}"
            }
            Draft(r, matches[i], ext, fp)
        }

        val existingFp = HashSet<String>()
        drafts.mapNotNull { it.fp }.chunked(400).forEach { existingFp += db.operationDao().findExistingFingerprints(it) }
        val existingExt = HashSet<String>()
        drafts.mapNotNull { it.ext }.chunked(400).forEach { existingExt += db.operationDao().findExistingExternalIds(accountId, it) }

        val rows = drafts.map { d ->
            val (errors, warnings) = issues(d.row, d.match.instrumentId, today)
            val dup = (d.fp != null && d.fp in existingFp) || (d.ext != null && d.ext in existingExt)
            val pr = PreviewRow(
                row = d.row,
                instrumentId = d.match.instrumentId,
                instrumentLabel = d.match.label,
                via = d.match.via,
                externalId = d.ext,
                fingerprint = d.fp,
                duplicate = dup,
                errors = errors,
                warnings = warnings,
                included = false
            )
            pr.copy(included = pr.importable)
        }
        val already = db.importBatchDao().findByHash(fileHash, accountId) != null
        ImportPreview(doc, fileName, fileHash, accountId, rows, already)
    }

    fun setIncluded(p: ImportPreview, rowIndex: Int, included: Boolean): ImportPreview =
        p.copy(rows = p.rows.map { if (it.row.index == rowIndex && it.importable) it.copy(included = included) else it })

    fun setAllIncluded(p: ImportPreview, included: Boolean): ImportPreview =
        p.copy(rows = p.rows.map { if (it.importable) it.copy(included = included) else it })

    /** Назначает инструмент строке и всем строкам с тем же идентификатором. */
    fun assign(p: ImportPreview, rowIndex: Int, instrumentId: Long, label: String?): ImportPreview {
        val target = p.rows.firstOrNull { it.row.index == rowIndex } ?: return p
        val key = ImportMatcher.identityKey(target.row)
        return p.copy(rows = p.rows.map {
            if (it.row.index == rowIndex || (it.instrumentId == null && ImportMatcher.identityKey(it.row) == key)) {
                revalidate(it.copy(instrumentId = instrumentId, instrumentLabel = label, via = "manual"))
            } else it
        })
    }

    suspend fun resolveOnline(p: ImportPreview): ImportPreview {
        val pending = p.rows.filter { it.instrumentId == null && it.row.needsInstrument() }
        if (pending.isEmpty()) return p
        val matches = matcher.resolve(pending.map { it.row }, true)
        val byIndex = HashMap<Int, Match>()
        pending.forEachIndexed { i, pr -> byIndex[pr.row.index] = matches[i] }
        return p.copy(rows = p.rows.map { pr ->
            val m = byIndex[pr.row.index]
            if (m?.instrumentId != null) revalidate(pr.copy(instrumentId = m.instrumentId, instrumentLabel = m.label, via = m.via)) else pr
        })
    }

    suspend fun commit(p: ImportPreview): ImportResult = withContext(Dispatchers.IO) {
        val chosen = p.rows.filter { it.included && it.importable && it.fingerprint != null }
        if (chosen.isEmpty()) return@withContext ImportResult(0L, 0, 0)
        val pairs = chosen.map { toOperation(it, p.accountId) to it.fingerprint!! }
        val batchId: Long = db.importBatchDao().insert(
            ImportBatchEntity(
                id = 0L,
                broker = p.doc.broker.name,
                fileName = p.fileName,
                fileHash = p.fileHash,
                accountId = p.accountId,
                importedAt = clock(),
                rowsTotal = p.rows.size,
                rowsImported = 0
            )
        )
        val n = portfolios.insertOperations(pairs, batchId)
        if (n == 0) portfolios.rollbackImport(batchId) else db.importBatchDao().updateImported(batchId, n)
        matcher.saveAliases(chosen)
        ImportResult(batchId, n, pairs.size - n)
    }

    private fun revalidate(pr: PreviewRow): PreviewRow {
        val (errors, warnings) = issues(pr.row, pr.instrumentId, today())
        val next = pr.copy(errors = errors, warnings = warnings)
        return next.copy(included = next.importable)
    }

    private fun toOperation(pr: PreviewRow, accountId: Long): Operation {
        val r = pr.row
        val type = r.type!!
        val date = r.date!!
        val qty = r.qty?.abs()
        val amount = r.effectiveAmountMinor() ?: 0L
        val trade = type == OperationType.BUY || type == OperationType.SELL
        val price: BigDecimal? = if (trade) unitPrice(r, qty, amount) else null
        return Operation(
            id = 0L,
            accountId = accountId,
            instrumentId = pr.instrumentId,
            type = type,
            tradeDate = date,
            settleDate = r.settleDate,
            ts = tsOf(date, r.secondsOfDay, r.index),
            qty = if (trade || type.changesQuantity) qty else null,
            price = price,
            amountMinor = amount,
            accruedMinor = r.accruedMinor,
            feeMinor = r.feeMinor,
            taxMinor = r.taxMinor,
            currency = r.currency,
            ratioNum = null,
            ratioDen = null,
            transferGroup = null,
            externalId = pr.externalId,
            source = OperationSource.IMPORT,
            note = r.note
        )
    }

    /** Цена за единицу в валюте (для облигаций рубли за штуку). Процентные цены пересчитываются из суммы. */
    private fun unitPrice(r: ParsedRow, qty: BigDecimal?, amountMinor: Long): BigDecimal? {
        val p = r.price
        if (!r.priceIsPercent && p != null) return p.abs()
        if (qty != null && qty.signum() > 0 && amountMinor > 0) {
            return BigDecimal.valueOf(amountMinor).movePointLeft(2)
                .divide(qty, 8, RoundingMode.HALF_UP).stripTrailingZeros()
        }
        return p?.abs()
    }

    private fun issues(r: ParsedRow, instrumentId: Long?, today: Int): Pair<List<String>, List<String>> {
        val errors = ArrayList(r.errors)
        val warnings = ArrayList(r.warnings)
        val t = r.type
        if (t != null) {
            if (r.needsInstrument() && instrumentId == null) {
                errors += "Инструмент не найден: ${r.ticker ?: r.isin ?: r.name ?: "—"}"
            }
            val trade = t == OperationType.BUY || t == OperationType.SELL
            val securitiesOnly = t == OperationType.WRITE_OFF ||
                ((t == OperationType.TRANSFER_IN || t == OperationType.TRANSFER_OUT) && r.needsInstrument())
            val qty = r.qty?.abs()
            val amount = r.effectiveAmountMinor()
            if ((trade || securitiesOnly) && (qty == null || qty.signum() <= 0)) errors += "Не указано количество"
            if (!securitiesOnly && (amount == null || amount <= 0L)) errors += "Не указана сумма"
            if (trade && qty != null && amount != null && r.price != null && !r.priceIsPercent) {
                val expected = Parse.minor(qty.multiply(r.price.abs()))
                if (expected != null && abs(expected - amount) > max(100L, amount / 100)) {
                    warnings += "Сумма не сходится с количеством × цена"
                }
            }
        }
        val d = r.date
        if (d != null) {
            if (d > today) warnings += "Дата в будущем"
            if (d < 10957) warnings += "Дата раньше 2000 года"
        }
        return errors to warnings
    }

    private fun today(): Int = LocalDate.now(MSK).toEpochDay().toInt()

    private fun tsOf(date: Int, secs: Int?, index: Int): Long =
        LocalDate.ofEpochDay(date.toLong()).atStartOfDay(MSK).toInstant().toEpochMilli() +
            (secs ?: 0) * 1000L + index.coerceIn(0, 86_000)

    private companion object {
        val MSK: ZoneId = ZoneId.of("Europe/Moscow")
    }
}
