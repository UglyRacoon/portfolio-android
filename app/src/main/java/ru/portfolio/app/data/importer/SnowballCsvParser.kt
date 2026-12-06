package ru.portfolio.app.data.importer

import ru.portfolio.app.domain.model.Broker
import ru.portfolio.app.domain.model.OperationType
import java.math.BigDecimal

/**
 * Импорт CSV-экспорта Snowball Income.
 * Формат: Event,Date,Symbol,Price,Quantity,Currency,FeeTax,Exchange,NKD,...
 * Суммы в CSV — в валюте операции; количество у выплат хранит сумму выплаты.
 */
object SnowballCsvParser {

    fun parse(bytes: ByteArray): ParsedDocument {
        val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        val table = Csv.read(text)
        if (table.isEmpty()) throw XlsxException("CSV пуст")
        val header = table.first().map { Parse.norm(it) }
        fun col(vararg names: String): Int? = header.indexOfFirst { h -> names.any { h == it || h.startsWith(it) } }.takeIf { it >= 0 }
        val cEvent = col("event")
        val cDate = col("date")
        val cSymbol = col("symbol")
        val cPrice = col("price")
        val cQty = col("quantity")
        val cCurrency = col("currency")
        val cFee = col("feetax")
        val cNkd = col("nkd")
        val cNote = col("note")
        if (cEvent == null || cDate == null || cSymbol == null) {
            throw XlsxException("Это не экспорт Snowball: нет колонок Event/Date/Symbol")
        }

        val rows = ArrayList<ParsedRow>()
        val notes = ArrayList<String>()
        var skipped = 0
        for (r in 1 until table.size) {
            val line = table[r]
            fun cell(i: Int?): String = i?.let { line.getOrNull(it) }?.trim().orEmpty()
            val event = cell(cEvent).uppercase()
            val date = Parse.date(cell(cDate))
            val symbol = cell(cSymbol)
            val currency = Parse.currency(cell(cCurrency)) ?: "RUB"
            val price = Parse.decimal(cell(cPrice))
            val qty = Parse.decimal(cell(cQty))
            val fee = Parse.minorOf(cell(cFee)) ?: 0L
            val nkdPer = Parse.decimal(cell(cNkd))
            val seconds = Parse.seconds(cell(cDate))
            if (event.isEmpty() || date == null) {
                skipped++
                continue
            }
            val isin = Parse.isin(symbol)
            val ticker = if (isin == null) Parse.ticker(symbol) else null
            val note = cell(cNote).takeIf { it.isNotEmpty() }

            val type = when (event) {
                "CASH_IN" -> OperationType.DEPOSIT
                "CASH_OUT" -> OperationType.WITHDRAW
                "BUY" -> OperationType.BUY
                "SELL" -> OperationType.SELL
                "DIVIDEND" -> OperationType.DIVIDEND
                "COUPON" -> OperationType.COUPON
                "AMORTISATION", "AMORTIZATION" -> OperationType.AMORTIZATION
                "REPAYMENT" -> OperationType.REDEMPTION
                "FEE" -> OperationType.FEE
                "TAX" -> OperationType.TAX
                "SPLIT" -> null
                else -> null
            }
            if (event == "SPLIT") {
                // Сплит не применяется автоматически (в CSV нет коэффициента), но строка видна в предпросмотре как ошибка
                rows += ParsedRow(
                    index = rows.size, source = "CSV · SPLIT", date = date, secondsOfDay = seconds, type = null,
                    ticker = if (isin == null) Parse.ticker(symbol) else null, isin = isin,
                    name = if (isin != null || Parse.ticker(symbol) != null) null else symbol,
                    currency = currency, note = cell(cNote).takeIf { it.isNotEmpty() },
                    errors = listOf("Сплит ${symbol}: в CSV нет коэффициента, добавьте корректировку вручную")
                )
                continue
            }
            if (type == null) {
                skipped++
                notes += "Неизвестное событие ${event.ifEmpty { "?" }} (${cell(cDate)})"
                continue
            }

            val amount: Long? = when (event) {
                "CASH_IN", "CASH_OUT", "DIVIDEND", "COUPON", "AMORTISATION", "AMORTIZATION" -> Parse.minor(qty)
                "REPAYMENT" -> Parse.minor((price ?: BigDecimal.ZERO).multiply(qty ?: BigDecimal.ONE))
                "BUY", "SELL" -> Parse.minor((price ?: BigDecimal.ZERO).multiply(qty ?: BigDecimal.ZERO))
                else -> Parse.minor(qty)
            }
            val accrued = if (nkdPer != null && qty != null && event in setOf("BUY", "SELL")) {
                Parse.minor(nkdPer.multiply(qty)) ?: 0L
            } else 0L
            val trade = event == "BUY" || event == "SELL"
            rows += ParsedRow(
                index = rows.size,
                source = "CSV · $event",
                date = date,
                secondsOfDay = seconds,
                type = type,
                ticker = ticker,
                isin = isin,
                name = if (isin != null || ticker != null) null else symbol,
                qty = if (trade || event == "REPAYMENT") qty?.abs() else null,
                price = if (trade) price?.abs() else null,
                amountMinor = amount,
                accruedMinor = accrued,
                feeMinor = if (trade) fee else 0L,
                currency = currency,
                externalId = null,
                note = note,
            )
        }
        if (skipped > 0) notes += "Пропущено строк: $skipped"
        val dates = rows.mapNotNull { it.date }
        return ParsedDocument(
            source = ImportSource.SNOWBALL_CSV,
            broker = Broker.OTHER,
            accountExternalId = null,
            accountName = "Snowball",
            periodFrom = dates.minOrNull(),
            periodTo = dates.maxOrNull(),
            rows = rows,
            notes = notes,
        )
    }
}

/** Минимальный RFC 4180: кавычки, запятые и переводы строк внутри кавычек. */
private object Csv {
    fun read(text: String): List<List<String>> {
        val out = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                quoted && ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    cell.append('"'); i++
                }
                ch == '"' -> quoted = !quoted
                !quoted && ch == ',' -> {
                    row.add(cell.toString()); cell.setLength(0)
                }
                !quoted && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(cell.toString()); cell.setLength(0)
                    if (row.any { it.isNotEmpty() }) out.add(row)
                    row = ArrayList()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            if (row.any { it.isNotEmpty() }) out.add(row)
        }
        return out
    }
}
