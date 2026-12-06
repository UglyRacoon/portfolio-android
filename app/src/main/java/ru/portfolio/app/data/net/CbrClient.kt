package ru.portfolio.app.data.net

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class CbrClient(
    private val http: Http,
    private val host: String = "www.cbr.ru"
) {

    suspend fun daily(date: Int? = null): CbrDaily? {
        val query = if (date == null) emptyList() else listOf("date_req" to requestDate(date))
        val bytes = http.getBytes(Urls.build(host, "scripts/XML_daily.asp", query))
        val parsed = parse(bytes)
        val rates = LinkedHashMap<String, BigDecimal>()
        for (entry in parsed.entries) {
            val code = entry.code?.uppercase() ?: continue
            val rate = entry.rate() ?: continue
            rates[code] = rate
        }
        if (rates.isEmpty()) return null
        val effective = parseCbrDate(parsed.rootDate) ?: date ?: return null
        return CbrDaily(effective, rates)
    }

    suspend fun dynamic(currency: String, from: Int, till: Int): List<CbrRate> {
        val code = currency.uppercase()
        val id = CBR_IDS[code] ?: return emptyList()
        if (till < from) return emptyList()
        val url = Urls.build(
            host,
            "scripts/XML_dynamic.asp",
            listOf(
                "date_req1" to requestDate(from),
                "date_req2" to requestDate(till),
                "VAL_NM_RQ" to id
            )
        )
        val parsed = parse(http.getBytes(url))
        val out = ArrayList<CbrRate>(parsed.entries.size)
        for (entry in parsed.entries) {
            val date = parseCbrDate(entry.date) ?: continue
            val rate = entry.rate() ?: continue
            out += CbrRate(code, date, rate)
        }
        out.sortBy { it.date }
        return out
    }

    suspend fun history(currencies: Collection<String>, from: Int, till: Int): List<CbrRate> {
        val out = ArrayList<CbrRate>()
        for (currency in currencies.map { it.uppercase() }.distinct()) {
            if (currency == "RUB" || !CBR_IDS.containsKey(currency)) continue
            out += dynamic(currency, from, till)
        }
        return out
    }

    private class Entry {
        var date: String? = null
        var code: String? = null
        var nominal: String? = null
        var value: String? = null
        var unitRate: String? = null

        fun rate(): BigDecimal? {
            val unit = decimal(unitRate)
            if (unit != null && unit.signum() > 0) return unit
            val value = decimal(value) ?: return null
            val nominal = decimal(nominal)?.takeIf { it.signum() > 0 } ?: BigDecimal.ONE
            val result = value.divide(nominal, MathContext.DECIMAL128)
            return if (result.signum() > 0) result else null
        }
    }

    private class Parsed(val rootDate: String?, val entries: List<Entry>)

    private fun parse(bytes: ByteArray): Parsed {
        val entries = ArrayList<Entry>()
        var rootDate: String? = null
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(bytes), "windows-1251")
            var current: Entry? = null
            var tag: String? = null
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name
                        when (name) {
                            "ValCurs" -> rootDate = parser.getAttributeValue(null, "Date")
                            "Valute", "Record" -> {
                                current = Entry().also { it.date = parser.getAttributeValue(null, "Date") }
                                tag = null
                            }
                            else -> tag = name
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val entry = current
                        if (entry != null) {
                            val text = parser.text.trim()
                            when (tag) {
                                "CharCode" -> entry.code = text
                                "Nominal" -> entry.nominal = text
                                "Value" -> entry.value = text
                                "VunitRate" -> entry.unitRate = text
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val name = parser.name
                        if (name == "Valute" || name == "Record") {
                            current?.let { entries += it }
                            current = null
                        }
                        tag = null
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            throw NetworkException("Некорректный ответ ЦБ РФ", null, e)
        }
        return Parsed(rootDate, entries)
    }

    private fun requestDate(epochDay: Int): String =
        LocalDate.ofEpochDay(epochDay.toLong()).format(REQUEST_FORMAT)

    private companion object {
        val REQUEST_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        val RESPONSE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

        val CBR_IDS: Map<String, String> = mapOf(
            "USD" to "R01235",
            "EUR" to "R01239",
            "CNY" to "R01375",
            "HKD" to "R01200",
            "GBP" to "R01035",
            "CHF" to "R01775",
            "KZT" to "R01335",
            "TRY" to "R01700J"
        )

        fun decimal(text: String?): BigDecimal? {
            if (text == null) return null
            val t = text.trim().replace(',', '.').replace(" ", "")
            if (t.isEmpty()) return null
            return try {
                BigDecimal(t)
            } catch (e: NumberFormatException) {
                null
            }
        }

        fun parseCbrDate(text: String?): Int? {
            if (text == null) return null
            return try {
                LocalDate.parse(text.trim(), RESPONSE_FORMAT).toEpochDay().toInt()
            } catch (e: Exception) {
                null
            }
        }
    }
}
