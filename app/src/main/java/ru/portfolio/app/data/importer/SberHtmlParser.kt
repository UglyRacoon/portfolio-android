package ru.portfolio.app.data.importer

import ru.portfolio.app.domain.model.Broker
import ru.portfolio.app.domain.model.OperationType
import java.math.BigDecimal

/**
 * Импорт HTML-отчёта СберИнвестиций (личный кабинет / выписка брокера).
 * В отчёте несколько таблиц: сделки, операции по счёту, дивиденды.
 * Извлекаем только таблицы с явными заголовками, остальное игнорируем.
 */
object SberHtmlParser {

    fun parse(bytes: ByteArray): ParsedDocument {
        val html = String(bytes, Charsets.UTF_8)
        if (!html.contains("<table", ignoreCase = true)) {
            throw XlsxException("В HTML-файле нет таблиц отчёта")
        }
        val rows = ArrayList<ParsedRow>()
        val notes = ArrayList<String>()
        var deals = 0
        var cash = 0
        var dividends = 0
        val tables = Html.tables(html)
        val nameToIsin = HashMap<String, String>()
        for (table in tables) {
            if (table.isEmpty()) continue
            val h = table.first().map { Parse.norm(it) }
            val ci = h.indexOfFirst { it.contains("isin") }
            val cn = h.indexOfFirst { it.startsWith("наименование") }
            if (ci < 0 || cn < 0) continue
            for (r in table.drop(1)) {
                val name = r.getOrNull(cn)?.trim().orEmpty()
                val isin = Parse.isin(r.getOrNull(ci))
                if (name.isNotEmpty() && isin != null) nameToIsin[Parse.norm(name)] = isin
            }
        }

        for (table in tables) {
            if (table.isEmpty()) continue
            val header = table.first().map { Parse.norm(it) }
            fun idx(vararg keys: String): Int? =
                header.indexOfFirst { h -> keys.any { h.startsWith(it) || h.contains(it) } }.takeIf { it >= 0 }

            if (header.any { it.startsWith("дата заключения") } && header.any { it.contains("код цб") }) {
                val cDate = idx("дата заключения")
                val cSettle = idx("дата расчетов")
                val cTime = idx("время заключения")
                val cName = idx("наименование")
                val cCode = idx("код цб")
                val cCur = idx("валюта")
                val cType = idx("вид")
                val cQty = idx("количество")
                val cPrice = idx("цена")
                val cAmount = idx("сумма")
                val cNkd = idx("нкд")
                val cFeeB = idx("комиссия брокера")
                val cFeeE = idx("комиссия биржи")
                val cNum = idx("номер сделки")
                for (r in table.drop(1)) {
                    fun c(i: Int?): String = i?.let { r.getOrNull(it) }?.trim().orEmpty()
                    val date = Parse.date(c(cDate)) ?: continue
                    val type = when {
                        Parse.norm(c(cType)).startsWith("покуп") -> OperationType.BUY
                        Parse.norm(c(cType)).startsWith("прода") -> OperationType.SELL
                        else -> continue
                    }
                    val code = c(cCode)
                    val isin = Parse.isin(code) ?: Parse.isin(c(cName))
                    val ticker = if (isin == null) Parse.ticker(code) else null
                    val qty = Parse.decimal(c(cQty))
                    val price = Parse.decimal(c(cPrice))
                    val amount = Parse.minorOf(c(cAmount))
                    val nkd = Parse.minorOf(c(cNkd)) ?: 0L
                    val fee = (Parse.minorOf(c(cFeeB)) ?: 0L) + (Parse.minorOf(c(cFeeE)) ?: 0L)
                    rows += ParsedRow(
                        index = rows.size,
                        source = "HTML · сделка",
                        date = date,
                        secondsOfDay = Parse.seconds(c(cTime)),
                        settleDate = Parse.date(c(cSettle)),
                        type = type,
                        ticker = ticker,
                        isin = isin,
                        name = c(cName).takeIf { it.isNotEmpty() },
                        qty = qty?.abs(),
                        price = price?.abs(),
                        amountMinor = amount,
                        accruedMinor = nkd,
                        feeMinor = fee,
                        currency = Parse.currency(c(cCur)) ?: "RUB",
                        externalId = c(cNum).takeIf { it.isNotEmpty() },
                    )
                    deals++
                }
                continue
            }

            if (header.any { it.startsWith("описание операции") } && header.any { it.startsWith("сумма зачисления") }) {
                val cDate = idx("дата")
                val cDesc = idx("описание операции")
                val cCur = idx("валюта")
                val cIn = idx("сумма зачисления")
                val cOut = idx("сумма списания")
                for (r in table.drop(1)) {
                    fun c(i: Int?): String = i?.let { r.getOrNull(it) }?.trim().orEmpty()
                    val date = Parse.date(c(cDate)) ?: continue
                    val desc = c(cDesc)
                    if (desc.isEmpty()) continue
                    val inn = Parse.minorOf(c(cIn)) ?: 0L
                    val out = Parse.minorOf(c(cOut)) ?: 0L
                    val n = Parse.norm(desc)
                    // Порядок важен: налог с дивидендов — это TAX, а не DIVIDEND; «Вывод дивидендов» — не WITHDRAW.
                    val type = when {
                        Parse.isTaxText(desc) -> OperationType.TAX
                        n.contains("пополнен") -> OperationType.DEPOSIT
                        n.startsWith("вывод") && !n.contains("дивиденд") && !n.contains("купон") -> OperationType.WITHDRAW
                        n.contains("купон") -> OperationType.COUPON
                        n.contains("амортизац") -> OperationType.AMORTIZATION
                        n.contains("дивиденд") -> OperationType.DIVIDEND
                        n.contains("комисси") -> OperationType.FEE
                        n.contains("налог") -> OperationType.TAX
                        else -> null
                    } ?: continue
                    val amount = if (inn > 0) inn else out
                    if (amount <= 0) continue
                    val name = cleanName(desc, type)
                    rows += ParsedRow(
                        index = rows.size,
                        source = "HTML · операция",
                        date = date,
                        type = type,
                        isin = nameToIsin[Parse.norm(name)],
                        name = name,
                        amountMinor = amount,
                        currency = Parse.currency(c(cCur)) ?: "RUB",
                        note = desc.take(160),
                    )
                    cash++
                }
                continue
            }

            if (header.any { it.startsWith("описание операции") } && header.any { it == "сумма" || it.startsWith("сумма") }) {
                val cDate = idx("дата")
                val cDesc = idx("описание операции")
                val cCur = idx("валюта")
                val cAmount = idx("сумма")
                for (r in table.drop(1)) {
                    fun c(i: Int?): String = i?.let { r.getOrNull(it) }?.trim().orEmpty()
                    val date = Parse.date(c(cDate)) ?: continue
                    val desc = c(cDesc)
                    val amount = Parse.minorOf(c(cAmount)) ?: continue
                    if (amount <= 0 || desc.isEmpty()) continue
                    val n = Parse.norm(desc)
                    val type = when {
                        Parse.isTaxText(desc) -> OperationType.TAX
                        n.contains("дивиденд") -> OperationType.DIVIDEND
                        n.contains("купон") -> OperationType.COUPON
                        else -> continue
                    }
                    val name = cleanName(desc, type)
                    rows += ParsedRow(
                        index = rows.size,
                        source = "HTML · выплата",
                        date = date,
                        type = type,
                        isin = nameToIsin[Parse.norm(name)],
                        name = name,
                        amountMinor = amount,
                        currency = Parse.currency(c(cCur)) ?: "RUB",
                        note = desc.take(160),
                    )
                    dividends++
                }
            }
        }

        if (rows.isEmpty()) throw XlsxException("В HTML не найдено ни сделок, ни выплат")
        notes += "Сделок: $deals · операций по счёту: $cash · выплат: $dividends"
        val dates = rows.mapNotNull { it.date }
        return ParsedDocument(
            source = ImportSource.SBER_HTML,
            broker = Broker.SBER,
            accountExternalId = null,
            accountName = "СберИнвестиции",
            periodFrom = dates.minOrNull(),
            periodTo = dates.maxOrNull(),
            rows = rows,
            notes = notes,
        )
    }

    private fun cleanName(desc: String, type: OperationType): String {
        var s = desc
        s = s.substringAfter("дивидендов", s)
        s = s.substringAfter("купонов", s)
        s = s.substringAfter("амортизация", s)
        s = s.substringBefore(". Налог")
        s = s.substringBefore(", номер купона")
        s = s.substringBefore(" (")
        s = s.replace(Regex("\\s+"), " ").trim().trim('.', ',', ';', ')', '(')
        return s.take(80).ifEmpty { type.label }
    }
}

private object Html {
    private val TABLE = Regex("<table[^>]*>(.*?)</table>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ROW = Regex("<tr[^>]*>(.*?)</tr>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val CELL = Regex("<t[dh][^>]*>(.*?)</t[dh]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun tables(html: String): List<List<List<String>>> =
        TABLE.findAll(html).map { m ->
            ROW.findAll(m.groupValues[1]).map { r ->
                CELL.findAll(r.groupValues[1]).map { c -> text(c.groupValues[1]) }.toList()
            }.filter { it.isNotEmpty() }.toList()
        }.filter { it.isNotEmpty() }.toList()

    private fun text(raw: String): String {
        var s = raw.replace(Regex("(?i)<br\\s*/?>"), " ")
            .replace(Regex("(?i)</(p|div|td|th)>"), " ")
            .replace(Regex("<[^>]+>"), " ")
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&#160;", " ")
            .replace("&mdash;", "—").replace("&ndash;", "–")
            .replace("&laquo;", "«").replace("&raquo;", "»").replace("&ruble;", "₽")
        // Числовые ссылки: только допустимые кодовые точки (>65535 раньше давали мусор через toChar)
        s = Regex("&#(\\d{1,7});").replace(s) { m ->
            val cp = m.groupValues[1].toIntOrNull()
            if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else ""
        }
        return s.replace(Regex("\\s+"), " ").trim()
    }
}
