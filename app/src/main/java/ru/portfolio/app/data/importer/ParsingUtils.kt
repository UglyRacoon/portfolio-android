package ru.portfolio.app.data.importer

import ru.portfolio.app.domain.calc.*
import ru.portfolio.app.domain.model.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale
import kotlin.math.floor

object Parse {
    private val SPACES = Regex("[\\s\\u00A0\\u2007\\u2009\\u202F]+")
    private val NUM_CLEAN = Regex("[^0-9,.+\\-()\\u2212\\u2013]")
    private val NUM_OK = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?$")
    private val DMY = Regex("(?<!\\d)(\\d{1,2})[./](\\d{1,2})[./](\\d{4}|\\d{2})(?!\\d)")
    private val YMD = Regex("(?<!\\d)(\\d{4})-(\\d{2})-(\\d{2})(?!\\d)")
    private val DMONY = Regex("(\\d{1,2})\\s+([а-я]{3,})\\.?\\s+(\\d{4})")
    private val HMS = Regex("(?<!\\d)(\\d{1,2}):(\\d{2})(?::(\\d{2}))?")
    private val SERIAL = Regex("^\\d{5}([.,]\\d+)?$")
    private val FRACTION = Regex("^\\d*[.,]\\d+$")
    private val ISIN = Regex("(?<![A-Z0-9])[A-Z]{2}[A-Z0-9]{9}[0-9](?![A-Z0-9])")
    private val TICKER = Regex("^[A-Za-z0-9]{1,12}$")
    private val MAX_MINOR = BigDecimal("900000000000000000")
    private val RU = Locale("ru")

    private val MONTHS = mapOf(
        "янв" to 1, "фев" to 2, "мар" to 3, "апр" to 4, "мая" to 5, "май" to 5, "июн" to 6,
        "июл" to 7, "авг" to 8, "сен" to 9, "окт" to 10, "ноя" to 11, "дек" to 12
    )
    private val CURRENCIES = listOf(
        "rub" to "RUB", "rur" to "RUB", "руб" to "RUB", "₽" to "RUB", "российск" to "RUB",
        "usd" to "USD", "доллар" to "USD", "$" to "USD",
        "eur" to "EUR", "евро" to "EUR", "€" to "EUR",
        "cny" to "CNY", "юан" to "CNY",
        "hkd" to "HKD", "гонконг" to "HKD",
        "gbp" to "GBP", "фунт" to "GBP", "£" to "GBP",
        "chf" to "CHF", "франк" to "CHF",
        "kzt" to "KZT", "тенге" to "KZT",
        "try" to "TRY", "лир" to "TRY"
    )

    fun clean(s: String?): String = SPACES.replace(s ?: "", " ").trim()

    fun norm(s: String?): String = clean(s).lowercase(RU).replace('ё', 'е')

    fun decimal(text: String?): BigDecimal? {
        var s = NUM_CLEAN.replace(text ?: return null, "")
        if (s.isEmpty()) return null
        s = s.replace('\u2212', '-').replace('\u2013', '-')
        val neg = s.startsWith("(") && s.endsWith(")")
        s = s.replace("(", "").replace(")", "")
        val comma = s.lastIndexOf(',')
        val dot = s.lastIndexOf('.')
        s = when {
            comma >= 0 && dot >= 0 -> if (comma > dot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
            comma >= 0 -> if (s.count { it == ',' } > 1) s.replace(",", "") else s.replace(',', '.')
            dot >= 0 && s.count { it == '.' } > 1 -> s.replace(".", "")
            else -> s
        }
        if (!NUM_OK.matches(s)) return null
        val v = try {
            BigDecimal(s)
        } catch (e: NumberFormatException) {
            return null
        }
        return if (neg) v.negate() else v
    }

    fun minor(d: BigDecimal?): Long? {
        if (d == null) return null
        val m = d.movePointRight(2).setScale(0, RoundingMode.HALF_UP)
        return if (m.abs() > MAX_MINOR) null else m.toLong()
    }

    fun minorOf(text: String?): Long? = minor(decimal(text))

    private fun ymd(y: Int, m: Int, d: Int): Int? {
        if (y !in 1990..2100) return null
        return try {
            LocalDate.of(y, m, d).toEpochDay().toInt()
        } catch (e: java.time.DateTimeException) {
            null
        }
    }

    fun date(text: String?): Int? {
        val s = clean(text)
        if (s.isEmpty()) return null
        DMY.find(s)?.let { m ->
            var y = m.groupValues[3].toInt()
            if (y < 100) y += 2000
            return ymd(y, m.groupValues[2].toInt(), m.groupValues[1].toInt())
        }
        YMD.find(s)?.let { m ->
            return ymd(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        DMONY.find(norm(s))?.let { m ->
            val mon = MONTHS[m.groupValues[2].take(3)] ?: return null
            return ymd(m.groupValues[3].toInt(), mon, m.groupValues[1].toInt())
        }
        if (SERIAL.matches(s)) {
            val v = s.replace(',', '.').toDouble()
            if (v in 20000.0..80000.0) return LocalDate.of(1899, 12, 30).plusDays(v.toLong()).toEpochDay().toInt()
        }
        return null
    }

    fun seconds(text: String?): Int? {
        val s = clean(text)
        HMS.find(s)?.let { m ->
            val h = m.groupValues[1].toInt()
            val mi = m.groupValues[2].toInt()
            val sec = m.groupValues[3].ifEmpty { "0" }.toInt()
            if (h < 24 && mi < 60 && sec < 60) return h * 3600 + mi * 60 + sec
        }
        if (FRACTION.matches(s)) {
            val v = s.replace(',', '.').toDouble()
            val f = v - floor(v)
            if (f > 0.0) return Math.round(f * 86400.0).toInt().coerceAtMost(86399)
        }
        return null
    }

    fun currency(text: String?): String? {
        val n = norm(text)
        if (n.isEmpty()) return null
        return CURRENCIES.firstOrNull { n.startsWith(it.first) }?.second
    }

    fun isin(text: String?): String? = ISIN.find(clean(text).uppercase())?.value

    fun ticker(text: String?): String? {
        val s = clean(text)
        return if (TICKER.matches(s) && isin(s) == null) s.uppercase() else null
    }

    /**
     * Налоговая строка: описание начинается с признака налога («Налог с дивидендов», «Удержан налог…»).
     * Описание выплаты, где налог упомянут после названия («Выплата дивидендов… Налог удержан»), таковой не считается.
     */
    fun isTaxText(text: String?): Boolean {
        val n = norm(text)
        return n.startsWith("налог") || n.startsWith("ндфл") ||
            (n.contains("налог") && (n.startsWith("удержан") || n.startsWith("списан")))
    }

    fun guessType(text: String?): OperationType? {
        val n = norm(text)
        if (n.isEmpty()) return null
        fun has(vararg k: String) = k.any { n.contains(it) }
        val securities = has("ценн", "ц/б", "бумаг")
        return when {
            isTaxText(text) -> OperationType.TAX
            has("конверт", "обмен валют") -> OperationType.FX_EXCHANGE
            securities && has("зачисл", "ввод", "поступл") -> OperationType.TRANSFER_IN
            securities && has("списан", "вывод") -> OperationType.TRANSFER_OUT
            has("амортиз", "частичное погашение") -> OperationType.AMORTIZATION
            has("погашение") -> OperationType.REDEMPTION
            has("купон") -> OperationType.COUPON
            has("ндфл") -> OperationType.TAX
            has("дивиденд") -> OperationType.DIVIDEND
            has("налог") -> OperationType.TAX
            has("комисси") -> OperationType.FEE
            has("покупк", "куплен") || n == "buy" -> OperationType.BUY
            has("продаж", "продан") || n == "sell" -> OperationType.SELL
            has("процент") -> OperationType.INTEREST
            has("пополнен", "зачислен", "внесен", "ввод ден", "поступлен") -> OperationType.DEPOSIT
            has("вывод", "снятие", "списание ден", "списание средств") -> OperationType.WITHDRAW
            else -> null
        }
    }

    fun field(header: String?): ImportField? {
        val n = norm(header)
        if (n.isEmpty() || n.length > 60) return null
        fun has(vararg k: String) = k.any { n.contains(it) }
        return when {
            has("расчет", "поставк", "settle") -> ImportField.SETTLE_DATE
            n == "время" || n.startsWith("время ") || n == "time" -> ImportField.TIME
            has("комисси") -> ImportField.FEE
            has("налог", "ндфл") -> ImportField.TAX
            has("нкд", "накопленн") -> ImportField.ACCRUED
            has("isin", "исин") -> ImportField.ISIN
            has("тикер", "secid", "код инструмента", "код бумаги", "код ц/б") -> ImportField.TICKER
            has("валют", "currency") -> ImportField.CURRENCY
            n.startsWith("дата") || n.startsWith("date") -> ImportField.DATE
            n.startsWith("номер") || n.startsWith("№") || has("идентификатор") -> ImportField.EXTERNAL_ID
            has("количеств", "кол-во", "qty", "quantity") -> ImportField.QTY
            has("цена", "price") -> ImportField.PRICE
            has("тип", "операц", "направлен", "вид сделки") -> ImportField.TYPE
            has("наименование", "название", "эмитент", "ценная бумага", "инструмент", "бумаг") -> ImportField.NAME
            has("сумма", "объем", "amount", "итого", "оборот") -> ImportField.AMOUNT
            has("комментар", "примечан", "назначен", "описани") -> ImportField.NOTE
            else -> null
        }
    }

    fun isPercentHeader(header: String?): Boolean {
        val n = norm(header)
        return n.contains("%") || n.contains("процент") || n.contains("номинал")
    }
}

/**
 * Ключ инструмента для дедупликации. Если строка сопоставлена с инструментом в базе, используется его id:
 * один и тот же бумаги из XLSX (тикер) и HTML (ISIN) дают одинаковый ключ. Иначе — тикер, ISIN или название.
 */
object ImportDedup {
    fun instrumentKey(instrumentId: Long?, r: ParsedRow): String =
        if (instrumentId != null) "id:$instrumentId" else (r.ticker ?: r.isin ?: Parse.norm(r.name))
}

object RowFingerprint {
    fun compute(
        accountId: Long,
        date: Int,
        type: OperationType,
        key: String?,
        qty: BigDecimal?,
        price: BigDecimal?,
        amountMinor: Long,
        index: Int
    ): String {
        fun num(v: BigDecimal?): String = v?.let { if (it.signum() == 0) "0" else it.stripTrailingZeros().toPlainString() } ?: ""
        val raw = "$accountId|$date|${type.name}|${key ?: ""}|${num(qty?.abs())}|${num(price?.abs())}|$amountMinor|#$index"
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
