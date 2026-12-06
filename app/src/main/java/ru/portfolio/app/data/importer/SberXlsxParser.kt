package ru.portfolio.app.data.importer

import ru.portfolio.app.domain.calc.*
import ru.portfolio.app.domain.model.*
import kotlin.math.abs

/**
 * Терпимый разбор XLSX-отчётов брокера. Образцов нет, поэтому парсер ищет блоки таблиц
 * по заголовкам (дата, тип, тикер, количество, цена, сумма и т. п.) на любом листе.
 * Если ничего не найдено, документ помечается needsMapping и колонки задаются вручную.
 */
object SberXlsxParser {
    private val ACCOUNT_RE = Regex("(?:договор|счет|счёт)[^\\d]{0,40}(\\d[\\d\\-/]{5,})", RegexOption.IGNORE_CASE)

    fun looksLikeSber(tables: List<RawTable>): Boolean =
        tables.any { t -> t.rows.take(30).any { r -> r.any { Parse.norm(it).contains("сбер") } } }

    fun parse(tables: List<RawTable>): ParsedDocument {
        val blocks = tables.flatMap { t -> detectBlocks(t).map { t to it } }
        val rows = ArrayList<ParsedRow>()
        for ((table, mapping) in blocks) rows += parseBlock(table, mapping, rows.size)
        val sber = looksLikeSber(tables)
        val notes = ArrayList<String>()
        if (blocks.isEmpty()) notes += "Таблицы операций не распознаны. Укажите колонки вручную."
        if (blocks.size > 1) {
            notes += "Найдено таблиц: ${blocks.size}. Если комиссии указаны и в сделках, и отдельными операциями, проверьте предпросмотр."
        }
        return build(tables, rows, blocks.map { it.second }, sber, notes, blocks.isEmpty())
    }

    fun applyMapping(tables: List<RawTable>, mapping: ColumnMapping): ParsedDocument {
        val table = tables.firstOrNull { it.sheet == mapping.sheet }
        val rows = if (table != null && mapping.isUsable) parseBlock(table, mapping, 0) else emptyList()
        val notes = if (rows.isEmpty()) listOf("По заданным колонкам строк не найдено.") else emptyList()
        return build(tables, rows, listOf(mapping), looksLikeSber(tables), notes, false)
    }

    private fun build(
        tables: List<RawTable>,
        rows: List<ParsedRow>,
        mappings: List<ColumnMapping>,
        sber: Boolean,
        notes: List<String>,
        needsMapping: Boolean
    ): ParsedDocument {
        val (account, period) = headerInfo(tables)
        val dates = rows.mapNotNull { it.date }
        return ParsedDocument(
            source = if (sber) ImportSource.SBER_XLSX else ImportSource.GENERIC_XLSX,
            broker = if (sber) Broker.SBER else Broker.OTHER,
            accountExternalId = account,
            accountName = null,
            periodFrom = period?.first ?: dates.minOrNull(),
            periodTo = period?.second ?: dates.maxOrNull(),
            rows = rows,
            notes = notes,
            tables = tables,
            mappings = mappings,
            needsMapping = needsMapping
        )
    }

    private fun headerInfo(tables: List<RawTable>): Pair<String?, Pair<Int, Int>?> {
        var account: String? = null
        var period: Pair<Int, Int>? = null
        for (t in tables) {
            for (r in t.rows.take(25)) {
                val text = r.joinToString(" ") { Parse.clean(it) }
                if (account == null) account = ACCOUNT_RE.find(text)?.groupValues?.get(1)
                if (period == null && Parse.norm(text).contains("период")) {
                    val ds = Regex("\\d{1,2}\\.\\d{1,2}\\.\\d{4}").findAll(text).mapNotNull { Parse.date(it.value) }.toList()
                    if (ds.size >= 2) period = ds.min() to ds.max()
                }
            }
        }
        return account to period
    }

    private fun isBlank(row: List<String>): Boolean = row.all { Parse.clean(it).isEmpty() }

    private fun headerColumns(row: List<String>): Map<ImportField, Int>? {
        val cols = LinkedHashMap<ImportField, Int>()
        row.forEachIndexed { i, cell ->
            val f = Parse.field(cell)
            if (f != null && f !in cols) cols[f] = i
        }
        if (cols.size < 3 || ImportField.DATE !in cols) return null
        if (ImportField.TYPE !in cols && ImportField.QTY !in cols && ImportField.AMOUNT !in cols) return null
        return cols
    }

    fun detectBlocks(table: RawTable): List<ColumnMapping> {
        val out = ArrayList<ColumnMapping>()
        var i = 0
        while (i < table.rows.size) {
            val cols = headerColumns(table.rows[i])
            if (cols == null) {
                i++
                continue
            }
            var end = i + 1
            while (end < table.rows.size && !isBlank(table.rows[end]) && headerColumns(table.rows[end]) == null) end++
            val pct = cols[ImportField.PRICE]?.let { Parse.isPercentHeader(table.rows[i].getOrNull(it)) } ?: false
            out += ColumnMapping(table.sheet, i, cols, end, null, "RUB", pct)
            i = end
        }
        return out
    }

    fun parseBlock(table: RawTable, m: ColumnMapping, startIndex: Int): List<ParsedRow> {
        val out = ArrayList<ParsedRow>()
        val end = minOf(m.endRow, table.rows.size)
        var idx = startIndex
        for (r in (m.headerRow + 1) until end) {
            val cells = table.rows[r]
            if (isBlank(cells)) continue
            val row = parseRow(cells, m, idx, "${table.sheet}:${r + 1}") ?: continue
            out += row
            idx++
        }
        return out
    }

    private fun parseRow(cells: List<String>, m: ColumnMapping, index: Int, ref: String): ParsedRow? {
        fun cell(f: ImportField): String = m.columns[f]?.let { cells.getOrNull(it) }?.let { Parse.clean(it) } ?: ""
        val first = Parse.norm(cells.firstOrNull { Parse.clean(it).isNotEmpty() })
        if (first.startsWith("итого") || first.startsWith("всего")) return null

        val errors = ArrayList<String>()
        val warnings = ArrayList<String>()
        val dateText = cell(ImportField.DATE)
        val date = Parse.date(dateText)
        if (date == null) errors += "Не распознана дата: «$dateText»"
        val secs = Parse.seconds(cell(ImportField.TIME)) ?: Parse.seconds(dateText)
        val settle = Parse.date(cell(ImportField.SETTLE_DATE))

        val typeText = cell(ImportField.TYPE)
        val qtyRaw = Parse.decimal(cell(ImportField.QTY))
        val price = Parse.decimal(cell(ImportField.PRICE))?.abs()
        var type = Parse.guessType(typeText) ?: m.defaultType
        if (type == null && typeText.isEmpty() && qtyRaw != null && price != null) {
            type = if (qtyRaw.signum() < 0) OperationType.SELL else OperationType.BUY
        }
        if (type == null) errors += "Не распознан тип операции: «$typeText»"
        if (type == OperationType.FX_EXCHANGE) errors += "Конвертация валюты не импортируется, внесите вручную"

        val qty = qtyRaw?.abs()
        var amount = Parse.minorOf(cell(ImportField.AMOUNT))?.let { abs(it) }
        if (amount == null && qty != null && price != null && !m.priceIsPercent) {
            amount = Parse.minor(qty.multiply(price))
        }
        val accrued = Parse.minorOf(cell(ImportField.ACCRUED))?.let { abs(it) } ?: 0L
        val fee = Parse.minorOf(cell(ImportField.FEE))?.let { abs(it) } ?: 0L
        val tax = Parse.minorOf(cell(ImportField.TAX))?.let { abs(it) } ?: 0L
        val currency = Parse.currency(cell(ImportField.CURRENCY)) ?: m.defaultCurrency

        val tickerText = cell(ImportField.TICKER)
        val name = cell(ImportField.NAME).ifEmpty { null }
        val isin = Parse.isin(cell(ImportField.ISIN)) ?: Parse.isin(tickerText) ?: Parse.isin(name)
        val ticker = Parse.ticker(tickerText)
        val source = "$ref: " + cells.joinToString(" | ") { Parse.clean(it) }.take(200)

        return ParsedRow(
            index = index,
            source = source,
            date = date,
            secondsOfDay = secs,
            settleDate = settle,
            type = type,
            ticker = ticker,
            isin = isin,
            name = name,
            qty = qty,
            price = price,
            priceIsPercent = m.priceIsPercent,
            amountMinor = amount,
            accruedMinor = accrued,
            feeMinor = fee,
            taxMinor = tax,
            currency = currency,
            externalId = cell(ImportField.EXTERNAL_ID).ifEmpty { null },
            note = cell(ImportField.NOTE).ifEmpty { null },
            errors = errors,
            warnings = warnings
        )
    }
}
