package ru.portfolio.app.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.portfolio.app.domain.model.Money
import ru.portfolio.app.domain.model.OperationType
import java.math.BigDecimal

/** Регрессии по импорту: классификация налогов и пополнений, числа, дедупликация, сплиты Snowball. */
class ImportRegressionTest {

    // ---- H-1: налог с дивидендов не должен становиться дивидендом ----

    @Test
    fun tax_on_dividends_is_tax_not_dividend() {
        assertEquals(OperationType.TAX, Parse.guessType("Налог с дивидендов"))
        assertEquals(OperationType.TAX, Parse.guessType("Удержание налога по дивидендам"))
        assertEquals(OperationType.TAX, Parse.guessType("Списание налога с дивидендов"))
    }

    @Test
    fun dividend_rows_stay_dividends() {
        assertEquals(OperationType.DIVIDEND, Parse.guessType("Дивиденды"))
        assertEquals(OperationType.DIVIDEND, Parse.guessType("Дивиденд"))
        // описание выплаты, в котором налог упомянут после дивиденда, остаётся дивидендом
        assertEquals(
            OperationType.DIVIDEND,
            Parse.guessType("Выплата дивидендов по акциям SBER. Налог удержан 13%")
        )
    }

    @Test
    fun sber_html_cash_tax_row_is_tax() {
        val html = """
            <html><body><table>
            <tr><th>Дата</th><th>Описание операции</th><th>Валюта</th><th>Сумма зачисления</th><th>Сумма списания</th></tr>
            <tr><td>05.03.2025</td><td>Налог с дивидендов по сделке</td><td>RUB</td><td></td><td>1 300,00</td></tr>
            <tr><td>04.03.2025</td><td>Пополнение счёта</td><td>RUB</td><td>10 000,00</td><td></td></tr>
            </table></body></html>
        """.trimIndent()
        val doc = SberHtmlParser.parse(html.toByteArray(Charsets.UTF_8))
        val tax = doc.rows.first { it.source.contains("операция") && it.amountMinor == 130_000L }
        assertEquals(OperationType.TAX, tax.type)
        assertTrue(doc.rows.none { it.type == OperationType.DIVIDEND })
    }

    // ---- H-2: пополнение валютного счёта — это пополнение, а не обмен ----

    @Test
    fun tinkoff_currency_account_deposit_is_deposit() {
        assertEquals(OperationType.DEPOSIT, TinkoffPdfParser.opType("пополнение валютного счёта", true))
        assertEquals(OperationType.DEPOSIT, TinkoffPdfParser.opType("зачисление на валютный счёт", true))
    }

    @Test
    fun tinkoff_currency_exchange_is_fx() {
        assertEquals(OperationType.FX_EXCHANGE, TinkoffPdfParser.opType("конвертация валюты", null))
        assertEquals(OperationType.FX_EXCHANGE, TinkoffPdfParser.opType("обмен валюты", null))
        assertEquals(OperationType.FX_EXCHANGE, TinkoffPdfParser.opType("покупка валюты", null))
    }

    // ---- M-1: списание денег — вывод, а не списание бумаг ----

    @Test
    fun tinkoff_money_debit_is_withdraw() {
        assertEquals(OperationType.WITHDRAW, TinkoffPdfParser.opType("списание денежных средств", false))
        assertEquals(OperationType.WITHDRAW, TinkoffPdfParser.opType("списание на вывод", false))
    }

    @Test
    fun tinkoff_securities_debit_stays_write_off() {
        assertEquals(OperationType.WRITE_OFF, TinkoffPdfParser.opType("списание ценных бумаг", false))
    }

    // ---- M-5: разбор чисел ----

    @Test
    fun amount_with_currency_suffix_parses() {
        assertEquals(0, BigDecimal("100").compareTo(Parse.decimal("100 EUR")))
        assertEquals(0, BigDecimal("1250.5").compareTo(Parse.decimal("1 250,50 USD")))
        assertEquals(0, BigDecimal("1234.56").compareTo(Parse.decimal("1 234,56 ₽")))
    }

    @Test
    fun multiple_dots_are_thousand_separators() {
        assertEquals(0, BigDecimal("1234567").compareTo(Parse.decimal("1.234.567")))
        assertEquals(0, BigDecimal("1234567").compareTo(Money.parse("1.234.567")))
        assertEquals(0, BigDecimal("1234567.89").compareTo(Money.parse("1,234,567.89")))
    }

    // ---- M-2: одинаковый инструмент даёт одинаковый ключ дедупликации ----

    @Test
    fun dedup_key_is_the_same_for_ticker_and_isin_rows_of_one_instrument() {
        val xlsx = ParsedRow(
            index = 0, source = "x", date = 19800, type = OperationType.BUY,
            ticker = "SBER", isin = "RU0009029540", name = "Сбербанк",
            qty = BigDecimal(10), price = BigDecimal("300"), amountMinor = 300_000L
        )
        val html = xlsx.copy(ticker = null, name = "ПАО Сбербанк")
        val kx = ImportDedup.instrumentKey(42L, xlsx)
        val kh = ImportDedup.instrumentKey(42L, html)
        assertEquals(kx, kh)
        val fx = RowFingerprint.compute(1L, 19800, OperationType.BUY, kx, BigDecimal(10), BigDecimal("300"), 300_000L, 0)
        val fh = RowFingerprint.compute(1L, 19800, OperationType.BUY, kh, BigDecimal(10), BigDecimal("300"), 300_000L, 0)
        assertEquals(fx, fh)
    }

    @Test
    fun dedup_key_without_instrument_falls_back_to_identity() {
        val r = ParsedRow(index = 0, source = "x", date = 1, type = OperationType.BUY, ticker = "SBER")
        assertEquals("SBER", ImportDedup.instrumentKey(null, r))
    }

    // ---- L-4: сплит Snowball попадает в предпросмотр как ошибка, а не молча пропадает ----

    @Test
    fun snowball_split_becomes_visible_error_row() {
        val csv = "Event,Date,Symbol,Price,Quantity,Currency,FeeTax,Exchange,NKD,FeeCurrency,DoNotAdjustCash,Note\n" +
            "CASH_IN,2024-01-01,,,100000,RUB,,,,,,\n" +
            "SPLIT,2024-03-01,SBER,,,RUB,,,,,,\n"
        val doc = SnowballCsvParser.parse(csv.toByteArray(Charsets.UTF_8))
        val row = doc.rows.firstOrNull { it.errors.isNotEmpty() }
        assertNotNull("сплит должен появиться строкой с ошибкой", row)
        assertTrue(row!!.errors.first().contains("сплит", ignoreCase = true))
    }
}
