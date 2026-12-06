package ru.portfolio.app.data.importer

import ru.portfolio.app.domain.model.Broker
import ru.portfolio.app.domain.model.OperationType
import java.math.BigDecimal
import java.time.LocalDate
import java.math.RoundingMode
import kotlin.math.abs

object TinkoffPdfParser {
    private enum class Sec(val title: String) {
        TRADES("Сделки"), CASH("Операции с денежными средствами"), PAYOUTS("Выплаты")
    }

    private class Col(var text: String, var x: Float, var xEnd: Float)
    private class Rule(pattern: String, val key: String, val score: Int) { val re = Regex(pattern) }
    private class Tbl(val sec: Sec, val cols: List<Col>, val keys: Map<String, List<Int>>, val head: Set<String>) {
        val rows = mutableListOf<Array<String>>()
        val src = mutableListOf<String>()
    }

    // ключи — имена ImportField, плюс служебные IN/OUT (зачисление/списание)
    private val rules = listOf(
        Rule("дата (расч|исполн|поставк)", "SETTLE_DATE", 3),
        Rule("дата (заключ|операц|сделк|выплат|платеж)", "DATE", 3),
        Rule("дата", "DATE", 1),
        Rule("время", "TIME", 2),
        Rule("(тип|вид) (сделки|операции|выплаты|дохода)", "TYPE", 3),
        Rule("^(тип|вид|операция)", "TYPE", 1),
        Rule("isin|исин", "ISIN", 3),
        Rule("код|тикер|символ", "TICKER", 2),
        Rule("наименование|название|эмитент|актив|бумаг", "NAME", 1),
        Rule("колич|кол-во", "QTY", 2),
        Rule("цена", "PRICE", 2),
        Rule("зачислен|приход|поступлен", "IN", 3),
        Rule("списан|расход", "OUT", 3),
        Rule("сумма (сделки|платеж|расчет|операции|выплат|дохода)|итого", "AMOUNT", 3),
        Rule("сумма|выплачен", "AMOUNT", 1),
        Rule("^(?!.*без).*нкд", "ACCRUED", 2),
        Rule("комисс", "FEE", 2),
        Rule("налог|удержан", "TAX", 2),
        Rule("валюта (платеж|расчет)", "CURRENCY", 2),
        Rule("валют", "CURRENCY", 1),
        Rule("примечан|комментар|назначен", "NOTE", 1),
        Rule("номер (сделки|операции)|№|номер", "EXTERNAL_ID", 2),
    )

    private val dateRe = Regex("\\d{2}\\.\\d{2}\\.\\d{4}(\\s+\\d{1,2}:\\d{2}(:\\d{2})?)?")
    private val dateFind = Regex("\\d{2}\\.\\d{2}\\.\\d{4}")
    private val timeRe = Regex("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?")
    private val headRe = Regex("^\\d+(\\.\\d+)*\\.?\\s+\\p{L}")
    private val isinRe = Regex("\\b[A-Z]{2}[A-Z0-9]{9}\\d\\b")
    private val nonNum = Regex("[^0-9,.\\-]")
    private val cashTradeRe = Regex("покупк|продаж|сделк")
    private val income = setOf(
        OperationType.DIVIDEND, OperationType.COUPON, OperationType.AMORTIZATION, OperationType.REDEMPTION
    )

    fun parse(bytes: ByteArray): ParsedDocument = try {
        doParse(bytes)
    } catch (e: Exception) {
        empty(listOf("Ошибка разбора PDF: ${e.message}"))
    }

    private fun empty(notes: List<String>) = ParsedDocument(
        ImportSource.TINKOFF_PDF, Broker.TINKOFF, null, null, null, null, emptyList(), notes,
        emptyList(), emptyList(), true
    )

    private fun doParse(bytes: ByteArray): ParsedDocument {
        val ex = PdfTextExtractor.extract(bytes)
        val lines = ex.pages.flatMap { it.lines }
        if (lines.isEmpty()) return empty(listOf(ex.error ?: "В PDF не найден текст"))
        val tbls = findTables(lines)

        var idx = 0
        fun rowsOf(sec: Sec, keep: (ParsedRow) -> Boolean = { true }) =
            tbls.filter { it.sec == sec }.flatMap { t ->
                t.rows.indices.mapNotNull { i ->
                    toRow(t, t.rows[i], t.src[i], idx + 1)?.takeIf(keep)?.also { idx++ }
                }
            }

        val trades = rowsOf(Sec.TRADES)
        val payouts = rowsOf(Sec.PAYOUTS)
        val cash = rowsOf(Sec.CASH) { !(payouts.isNotEmpty() && it.type in income) }
        val rows = trades + payouts + cash

        val notes = mutableListOf<String>()
        if (ex.error != null) notes += ex.error!!
        if (cash.isNotEmpty() && trades.isNotEmpty()) notes += "Покупки/продажи из раздела денежных средств пропущены (учтены в сделках)"
        if (payouts.isNotEmpty()) notes += "Выплаты из раздела денежных средств пропущены (учтены в разделе выплат)"

        val head = lines.take(80)
        val per = head.firstNotNullOfOrNull { l ->
            if ("период" in norm(l.text)) Regex("(\\d{2}\\.\\d{2}\\.\\d{4}).{1,30}?(\\d{2}\\.\\d{2}\\.\\d{4})").find(l.text) else null
        }
        val acc = head.firstNotNullOfOrNull {
            Regex("(?i)договор\\w*[^\\d\\n]{0,25}(\\d{5,})").find(it.text)?.groupValues?.get(1)
        }
        val name = head.firstOrNull { l -> norm(l.text).let { it.startsWith("клиент") || it.startsWith("инвестор") } }
            ?.text?.substringAfter(':', "")?.trim()?.takeIf { it.isNotEmpty() }

        var tables = emptyList<RawTable>()
        var mappings = emptyList<ColumnMapping>()
        if (rows.isEmpty()) {
            notes += "Не удалось распознать операции в PDF, требуется ручное сопоставление колонок"
            tables = if (tbls.isEmpty()) {
                listOf(RawTable("PDF", lines.take(3000).map { l -> l.cells.map { it.text } }))
            } else {
                tbls.mapIndexed { n, t -> RawTable("${t.sec.title} ${n + 1}", listOf(t.cols.map { it.text }) + t.rows.map { it.toList() }) }
            }
            mappings = tbls.mapIndexed { n, t ->
                val cols = t.keys.mapNotNull { (k, v) ->
                    runCatching { ImportField.valueOf(k) }.getOrNull()?.let { it to v.first() }
                }.toMap().toMutableMap()
                if (ImportField.AMOUNT !in cols) (t.keys["IN"] ?: t.keys["OUT"])?.let { cols[ImportField.AMOUNT] = it.first() }
                val pc = t.keys["PRICE"]?.firstOrNull()?.let { t.cols[it].text.contains("%") } == true
                ColumnMapping("${t.sec.title} ${n + 1}", 0, cols, priceIsPercent = pc)
            }
        }
        return ParsedDocument(
            source = ImportSource.TINKOFF_PDF, broker = Broker.TINKOFF,
            accountExternalId = acc, accountName = name,
            periodFrom = per?.let { Parse.date(it.groupValues[1]) },
            periodTo = per?.let { Parse.date(it.groupValues[2]) },
            rows = rows, notes = notes, tables = tables, mappings = mappings, needsMapping = rows.isEmpty()
        )
    }

    private fun norm(s: String) = s.lowercase().replace('ё', 'е').replace('\u00A0', ' ').trim()

    private fun isData(l: PdfLine) = l.cells.any { dateRe.matches(it.text.trim()) }

    private fun secOf(l: PdfLine): Sec? {
        val t = norm(l.text)
        if (l.cells.size > 2 || t.length > 150 || "неисполн" in t || isData(l)) return null
        val head = headRe.containsMatchIn(t) || t.startsWith("информация")
        return when {
            "денежн" in t && "средств" in t && (head || t.startsWith("операции") || t.startsWith("движение")) -> Sec.CASH
            "сделк" in t && (head || t.startsWith("сделки")) -> Sec.TRADES
            "выплат" in t && (head || t.startsWith("выплаты")) -> Sec.PAYOUTS
            else -> null
        }
    }

    private fun headerCols(lines: List<PdfLine>): List<Col> {
        val cols = mutableListOf<Col>()
        for (c in lines.flatMap { it.cells }) {
            val m = cols.firstOrNull { minOf(it.xEnd, c.xEnd) - maxOf(it.x, c.x) > 0f }
            if (m == null) cols += Col(c.text, c.x, c.xEnd)
            else { m.text += " " + c.text; m.x = minOf(m.x, c.x); m.xEnd = maxOf(m.xEnd, c.xEnd) }
        }
        return cols.sortedBy { it.x }
    }

    private fun classify(cols: List<Col>): Map<String, List<Int>> {
        val scored = cols.mapIndexedNotNull { i, c ->
            val t = norm(c.text)
            rules.filter { it.re.containsMatchIn(t) }.maxByOrNull { it.score }?.let { Triple(i, it.key, it.score) }
        }
        return scored.groupBy({ it.second }, { it.first to it.third }).mapValues { (k, v) ->
            if (k == "FEE" || k == "TAX") v.map { it.first } else listOf(v.maxByOrNull { it.second }!!.first)
        }
    }

    private fun place(t: Tbl, l: PdfLine, row: Array<String>) = l.cells.forEach { c ->
        val ov = { i: Int -> minOf(t.cols[i].xEnd, c.xEnd) - maxOf(t.cols[i].x, c.x) }
        var i = t.cols.indices.maxByOrNull(ov)!!
        if (ov(i) <= 0f) {
            val m = (c.x + c.xEnd) / 2
            i = t.cols.indices.minByOrNull { abs((t.cols[it].x + t.cols[it].xEnd) / 2 - m) }!!
        }
        row[i] = (row[i] + " " + c.text).trim()
    }

    private fun findTables(lines: List<PdfLine>): List<Tbl> {
        val res = mutableListOf<Tbl>()
        var cur: Tbl? = null
        var prev: PdfLine? = null
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            val c = cur
            if (c != null && l.text in c.head) { i++; continue }
            val sec = secOf(l)
            if (sec != null) {
                val blk = mutableListOf<PdfLine>()
                var j = i + 1
                while (j < lines.size && blk.size < 5 && !isData(lines[j]) && secOf(lines[j]) == null) blk += lines[j++]
                val hdr = blk.indices.firstNotNullOfOrNull { k ->
                    val cols = headerCols(blk.drop(k))
                    val keys = classify(cols)
                    if (keys.size >= 3 && "DATE" in keys) Triple(k, cols, keys) else null
                }
                cur = hdr?.let { (k, cols, keys) ->
                    Tbl(sec, cols, keys, blk.drop(k).map { it.text }.toSet()).also { res += it }
                }
                prev = null
                i = if (hdr != null) j else i + 1
                continue
            }
            if (c == null) { i++; continue }
            val t = norm(l.text)
            if (l.cells.size <= 2 && !isData(l) && (headRe.containsMatchIn(t) || "неисполн" in t)) {
                cur = null; i++; continue
            }
            if (t.startsWith("итого")) { i++; continue }
            if (isData(l)) {
                val row = Array(c.cols.size) { "" }
                place(c, l, row)
                c.rows += row
                c.src += l.cells.joinToString(" | ") { it.text }
            } else if (c.rows.isNotEmpty() && prev != null && prev.page == l.page &&
                abs(l.y - prev.y) <= prev.height * 2.5f
            ) {
                place(c, l, c.rows.last())
                c.src[c.src.lastIndex] += " / " + l.text
            }
            prev = l
            i++
        }
        return res
    }

    private fun num(s: String?): BigDecimal? {
        val c = s?.replace('−', '-')?.replace(nonNum, "") ?: return null
        return if (c.any { it.isDigit() }) Parse.decimal(c) else null
    }

    private fun minor(s: String?): Long? =
        num(s)?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong()

    private fun epoch(s: String?): Int? =
        s?.let { dateFind.find(it)?.value }?.let { Parse.date(it) }

    private fun cur(s: String?): String {
        val t = norm(s ?: "")
        return when {
            t.isEmpty() || "rub" in t || "руб" in t -> "RUB"
            "usd" in t || "долл" in t -> "USD"
            "eur" in t || "евро" in t -> "EUR"
            "cny" in t || "юан" in t -> "CNY"
            Regex("[a-z]{3}").matches(t) -> t.uppercase()
            else -> "RUB"
        }
    }

    /**
     * Тип операции денежного раздела. Порядок важен: «Пополнение валютного счёта» — это пополнение,
     * а не обмен валюты; «Списание денежных средств» — вывод, а не списание бумаг.
     */
    internal fun opType(t: String, credit: Boolean?): OperationType? = when {
        "налог" in t -> OperationType.TAX
        "комисс" in t -> OperationType.FEE
        "дивиденд" in t -> OperationType.DIVIDEND
        "купон" in t -> OperationType.COUPON
        "амортиз" in t -> OperationType.AMORTIZATION
        "погашен" in t -> OperationType.REDEMPTION
        "процент" in t -> OperationType.INTEREST
        "пополнен" in t || "ввод" in t || "внесен" in t || "зачислен" in t -> OperationType.DEPOSIT
        "вывод" in t || "вывед" in t -> OperationType.WITHDRAW
        isFxText(t) -> OperationType.FX_EXCHANGE
        "перевод" in t -> if (credit == true) OperationType.TRANSFER_IN else OperationType.TRANSFER_OUT
        "списан" in t && MONEY_DEBIT.any { it in t } -> OperationType.WITHDRAW
        "списан" in t -> OperationType.WRITE_OFF
        else -> null
    }

    private fun isFxText(t: String): Boolean =
        "конверт" in t || "обмен" in t || (("покупк" in t || "продаж" in t) && "валют" in t)

    private val MONEY_DEBIT = listOf("денеж", "средств", "рубл", "валют")

    private fun toRow(t: Tbl, r: Array<String>, src: String, index: Int): ParsedRow? {
        fun s(k: String) = t.keys[k]?.firstOrNull()?.let { r[it].trim() }?.takeIf { it.isNotEmpty() }
        fun money(k: String) = s(k)?.let { minor(it) }
        fun sum(k: String) = t.keys[k].orEmpty().sumOf { abs(minor(r[it]) ?: 0L) }
        val all = r.joinToString(" ")
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val inn = money("IN")
        val out = money("OUT")
        val credit = if (inn != null && inn != 0L) true else if (out != null && out != 0L) false else null
        val txt = norm(listOfNotNull(s("TYPE"), s("NOTE")).joinToString(" ").ifBlank { all })
        val type = if (t.sec == Sec.TRADES) when {
            "покуп" in txt -> OperationType.BUY
            "продаж" in txt -> OperationType.SELL
            else -> null
        } else opType(txt, credit)
        if (t.sec == Sec.CASH && type == null && cashTradeRe.containsMatchIn(txt)) return null

        val qty = num(s("QTY"))?.abs()
        val price = num(s("PRICE"))?.abs()
        val pc = t.keys["PRICE"]?.firstOrNull()?.let { t.cols[it].text.contains("%") } == true
        var amount = listOfNotNull(inn, out, money("AMOUNT")).map { abs(it) }.firstOrNull { it != 0L }
        if (amount == null && t.sec == Sec.TRADES && qty != null && price != null && !pc) {
            amount = qty.multiply(price).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
            warnings += "Сумма рассчитана как количество × цена"
        }
        val date = epoch(s("DATE"))
        if (type == null) errors += "Не удалось определить тип операции"
        if (amount == null) errors += "Не найдена сумма"
        if (date == null) errors += "Не распознана дата"
        if (t.sec == Sec.TRADES && (qty == null || price == null)) errors += "Нет количества или цены"

        val isin = isinRe.find(s("ISIN") ?: all)?.value
        val tm = timeRe.find(s("TIME") ?: s("DATE") ?: "")
        val secs = tm?.let {
            it.groupValues[1].toInt() * 3600 + it.groupValues[2].toInt() * 60 + (it.groupValues[3].toIntOrNull() ?: 0)
        }
        return ParsedRow(
            index = index, source = src, date = date, secondsOfDay = secs,
            settleDate = epoch(s("SETTLE_DATE")), type = type,
            ticker = s("TICKER")?.takeIf { it != isin }, isin = isin, name = s("NAME"),
            qty = qty, price = price, priceIsPercent = pc, amountMinor = amount,
            accruedMinor = sum("ACCRUED"), feeMinor = sum("FEE"), taxMinor = sum("TAX"),
            currency = cur(s("CURRENCY")), externalId = s("EXTERNAL_ID"), note = s("NOTE"),
            errors = errors, warnings = warnings
        )
    }
}
