package ru.portfolio.app.data.net

import java.math.BigDecimal
import java.time.LocalDate
import java.util.TreeMap

class SmartLabClient(
    private val http: Http,
    private val host: String = "smart-lab.ru",
    private val limiter: RateLimiter = RateLimiter(2_000)
) {

    suspend fun dividends(ticker: String): List<SmartLabDividend> {
        val t = ticker.trim().uppercase()
        if (!TICKER.matches(t)) return emptyList()
        limiter.acquire()
        val html = softly {
            http.getString(Urls.build(host, "q/$t/dividend/", emptyList()), retries = 0)
        } ?: return emptyList()
        return try {
            parse(t, html)
        } catch (e: Exception) {
            emptyList()
        }
    }

    internal fun parse(ticker: String, html: String): List<SmartLabDividend> {
        val out = TreeMap<Int, SmartLabDividend>()
        var recordIdx = -1
        var valueIdx = -1
        var currency = "RUB"
        for (rowMatch in ROW.findAll(html)) {
            val cells = CELL.findAll(rowMatch.groupValues[1]).map { clean(it.groupValues[2]) }.toList()
            if (cells.isEmpty()) continue
            val lower = cells.map { it.lowercase() }
            var rIdx = lower.indexOfFirst { it.contains("реестр") }
            if (rIdx < 0) rIdx = lower.indexOfFirst { it.contains("отсечк") }
            val vIdx = lower.indexOfFirst {
                it.contains("дивиденд") && !it.contains("доход") && !it.contains("%") && !it.contains("дата")
            }
            if (rIdx >= 0 && vIdx >= 0) {
                recordIdx = rIdx
                valueIdx = vIdx
                currency = detectCurrency(lower[vIdx])
                continue
            }
            if (recordIdx < 0 || valueIdx < 0) continue
            val date = parseDate(cells.getOrNull(recordIdx)) ?: continue
            val value = parseValue(cells.getOrNull(valueIdx)) ?: continue
            out[date] = SmartLabDividend(ticker, date, value, currency)
        }
        return out.values.toList()
    }

    private fun detectCurrency(header: String): String = when {
        header.contains("usd") || header.contains('$') || header.contains("долл") -> "USD"
        header.contains("eur") || header.contains('€') || header.contains("евро") -> "EUR"
        header.contains("cny") || header.contains("юан") -> "CNY"
        else -> "RUB"
    }

    private fun clean(html: String): String {
        var text = TAG.replace(html, " ")
        text = text.replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
        return WHITESPACE.replace(text, " ").trim()
    }

    private fun parseDate(text: String?): Int? {
        if (text == null) return null
        return try {
            val ru = DATE_RU.find(text)
            if (ru != null) {
                val (d, m, y) = ru.destructured
                return LocalDate.of(y.toInt(), m.toInt(), d.toInt()).toEpochDay().toInt()
            }
            val iso = DATE_ISO.find(text)
            if (iso != null) {
                val (y, m, d) = iso.destructured
                return LocalDate.of(y.toInt(), m.toInt(), d.toInt()).toEpochDay().toInt()
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun parseValue(text: String?): BigDecimal? {
        if (text == null) return null
        val compact = text.replace(" ", "")
        val match = NUMBER.find(compact) ?: return null
        return try {
            val value = BigDecimal(match.value.replace(',', '.'))
            if (value.signum() > 0) value else null
        } catch (e: NumberFormatException) {
            null
        }
    }

    private companion object {
        val TICKER = Regex("[A-Z0-9._-]{1,20}")
        val OPTIONS = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        val ROW = Regex("<tr[^>]*>(.*?)</tr>", OPTIONS)
        val CELL = Regex("<t[dh][^>]*>(.*?)</t[dh]>", OPTIONS)
        val TAG = Regex("<[^>]+>")
        val WHITESPACE = Regex("\\s+")
        val DATE_RU = Regex("(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})")
        val DATE_ISO = Regex("(\\d{4})-(\\d{2})-(\\d{2})")
        val NUMBER = Regex("\\d+(?:[.,]\\d+)?")
    }
}
