package ru.portfolio.app.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.portfolio.app.domain.model.OperationType

class ImportParsersTest {

    private fun resource(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream(name)!!.use { it.readBytes() }

    @Test
    fun snowball_csv_reads_operations() {
        val doc = SnowballCsvParser.parse(resource("snowball.csv"))
        assertEquals(12, doc.rows.size)
        val types = doc.rows.mapNotNull { it.type }.toSet()
        assertTrue(OperationType.BUY in types)
        assertTrue(OperationType.DIVIDEND in types)
        assertTrue(OperationType.AMORTIZATION in types)
        assertTrue(OperationType.DEPOSIT in types)
        val firstBuy = doc.rows.first { it.type == ru.portfolio.app.domain.model.OperationType.BUY }
        assertEquals("SBER", firstBuy.ticker)
        assertEquals(400, firstBuy.qty!!.toInt())
        assertEquals(10_000_000L, firstBuy.amountMinor)
    }

    @Test
    fun sber_html_reads_deals_and_cash() {
        val doc = SberHtmlParser.parse(resource("sber.html"))
        assertTrue("rows=${doc.rows.size}", doc.rows.size > 15)
        val deals = doc.rows.count { it.source.contains("сделка") }
        val ops = doc.rows.count { it.source.contains("операция") }
        val pays = doc.rows.count { it.source.contains("выплата") }
        assertTrue("deals=$deals", deals > 10)
        assertTrue("ops=$ops", ops > 5)
        assertTrue("pays=$pays", pays > 0)
        val deal = doc.rows.first { it.source.contains("сделка") }
        assertTrue(deal.ticker != null || deal.isin != null)
        assertTrue(deal.qty!!.signum() > 0)
    }
}
