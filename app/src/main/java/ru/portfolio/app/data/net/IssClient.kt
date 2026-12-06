package ru.portfolio.app.data.net

import kotlinx.coroutines.CancellationException
import ru.portfolio.app.domain.model.AssetClass
import ru.portfolio.app.domain.model.BondPaymentKind
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.util.TreeMap
import kotlin.math.roundToInt

internal fun normalizeIssCurrency(code: String?): String? {
    if (code == null) return null
    val c = code.trim().uppercase()
    if (c.isEmpty()) return null
    return when (c) {
        "SUR", "RUR", "RUB" -> "RUB"
        else -> c
    }
}

class IssClient(
    private val http: Http,
    private val host: String = "iss.moex.com"
) {

    suspend fun boardSnapshot(spec: BoardSpec): List<IssBoardRow> {
        val url = Urls.build(
            host,
            "iss/engines/${spec.engine}/markets/${spec.market}/boards/${spec.board}/securities.json",
            listOf("iss.meta" to "off", "iss.only" to "securities,marketdata")
        )
        return mapBoard(spec, IssJson.parse(http.getString(url)))
    }

    suspend fun securityOnBoard(spec: BoardSpec, secid: String): IssBoardRow? {
        if (!validSecid(secid)) return null
        val url = Urls.build(
            host,
            "iss/engines/${spec.engine}/markets/${spec.market}/boards/${spec.board}/securities/$secid.json",
            listOf("iss.meta" to "off", "iss.only" to "securities,marketdata")
        )
        return mapBoard(spec, IssJson.parse(http.getString(url))).firstOrNull()
    }

    suspend fun resolve(secid: String): IssBoardRow? {
        if (!validSecid(secid)) return null
        val located = locate(secid)
        for (spec in located.specs) {
            val row = softly { securityOnBoard(spec, secid) }
            if (row != null) return row
        }
        return located.fallback?.let { IssBoardRow(it, null) }
    }

    suspend fun search(query: String): List<IssSearchHit> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val url = Urls.build(
            host,
            "iss/securities.json",
            listOf("q" to q, "iss.meta" to "off", "iss.only" to "securities", "limit" to "20")
        )
        val table = IssJson.parse(http.getString(url))["securities"] ?: return emptyList()
        return table.rows().mapNotNull { r ->
            val secid = r.str("secid") ?: return@mapNotNull null
            IssSearchHit(
                secid = secid,
                shortName = r.str("shortname"),
                name = r.str("name"),
                isin = r.str("isin"),
                isTraded = r.int("is_traded") == 1,
                type = r.str("type"),
                group = r.str("group"),
                primaryBoard = r.str("primary_boardid")
            )
        }
    }

    suspend fun history(
        market: String,
        board: String?,
        secid: String,
        from: Int,
        till: Int
    ): List<HistoryPoint> {
        if (!validSecid(secid) || till < from) return emptyList()
        val path = if (board == null) {
            "iss/history/engines/stock/markets/$market/securities/$secid.json"
        } else {
            "iss/history/engines/stock/markets/$market/boards/$board/securities/$secid.json"
        }
        val byDate = TreeMap<Int, Double>()
        var start = 0
        var pages = 0
        while (pages < MAX_PAGES) {
            val url = Urls.build(
                host,
                path,
                listOf(
                    "iss.meta" to "off",
                    "iss.only" to "history,history.cursor",
                    "from" to iso(from),
                    "till" to iso(till),
                    "start" to start.toString()
                )
            )
            val tables = IssJson.parse(http.getString(url))
            val rows = tables["history"]?.rows().orEmpty()
            for (r in rows) {
                val date = r.date("tradedate") ?: continue
                val close = r.dbl("legalcloseprice") ?: r.dbl("close") ?: r.dbl("waprice") ?: continue
                if (close > 0.0) byDate[date] = close
            }
            pages++
            if (rows.isEmpty()) break
            val cursor = tables["history.cursor"]?.rows()?.firstOrNull()
            val next: Int? = if (cursor != null) {
                val index = cursor.int("index")
                val total = cursor.int("total")
                val size = cursor.int("pagesize")
                if (index != null && total != null && size != null && size > 0) {
                    val n = index + size
                    if (n < total) n else null
                } else {
                    null
                }
            } else if (rows.size >= PAGE_SIZE) {
                start + rows.size
            } else {
                null
            }
            if (next == null) break
            start = next
        }
        return byDate.map { HistoryPoint(it.key, it.value) }
    }

    suspend fun instrumentHistory(spec: BoardSpec, secid: String, from: Int, till: Int): List<HistoryPoint> =
        history(spec.market, spec.board, secid, from, till)

    suspend fun indexHistory(secid: String, from: Int, till: Int): List<HistoryPoint> =
        history("index", null, secid, from, till)

    suspend fun dividends(secid: String): List<IssDividend> {
        if (!validSecid(secid)) return emptyList()
        val url = Urls.build(
            host,
            "iss/securities/$secid/dividends.json",
            listOf("iss.meta" to "off", "iss.only" to "dividends")
        )
        val table = IssJson.parse(http.getString(url))["dividends"] ?: return emptyList()
        val byDate = TreeMap<Int, IssDividend>()
        for (r in table.rows()) {
            val date = r.date("registryclosedate") ?: continue
            val value = r.dec("value") ?: continue
            if (value.signum() <= 0) continue
            val currency = normalizeIssCurrency(r.str("currencyid")) ?: "RUB"
            byDate[date] = IssDividend(secid, date, value, currency)
        }
        return byDate.values.toList()
    }

    suspend fun bondization(secid: String): IssBondization? {
        if (!validSecid(secid)) return null
        val url = Urls.build(
            host,
            "iss/securities/$secid/bondization.json",
            listOf(
                "iss.meta" to "off",
                "iss.only" to "coupons,amortizations,offers",
                "limit" to "unlimited"
            )
        )
        val tables = IssJson.parse(http.getString(url))
        val coupons = tables["coupons"]?.rows().orEmpty()
        val amorts = tables["amortizations"]?.rows().orEmpty()
        val offers = tables["offers"]?.rows().orEmpty()

        val initial = (coupons.asSequence() + amorts.asSequence())
            .mapNotNull { it.dec("initialfacevalue") }
            .firstOrNull { it.signum() > 0 }

        val payments = ArrayList<IssBondPayment>()
        for (r in coupons) {
            val date = r.date("coupondate") ?: continue
            val value = r.dec("value") ?: continue
            if (value.signum() <= 0) continue
            payments += IssBondPayment(
                kind = BondPaymentKind.COUPON,
                payDate = date,
                recordDate = r.date("recorddate"),
                perBond = value,
                currency = normalizeIssCurrency(r.str("faceunit")) ?: "RUB",
                faceAfter = null
            )
        }

        var face: BigDecimal? = initial
        for (r in amorts.sortedBy { it.date("amortdate") ?: Int.MAX_VALUE }) {
            val date = r.date("amortdate") ?: continue
            var amount = r.dec("value")
            if (amount == null) {
                val pct = r.dec("valueprc")
                if (pct != null && initial != null) {
                    amount = initial.multiply(pct).divide(HUNDRED, MathContext.DECIMAL128)
                }
            }
            if (amount == null || amount.signum() <= 0) continue
            val after = face?.subtract(amount)
            val matured = after != null && after.compareTo(MIN_FACE) < 0
            val faceAfter = if (matured) BigDecimal.ZERO else after
            face = faceAfter
            payments += IssBondPayment(
                kind = if (matured) BondPaymentKind.MATURITY else BondPaymentKind.AMORT,
                payDate = date,
                recordDate = null,
                perBond = amount,
                currency = normalizeIssCurrency(r.str("faceunit")) ?: "RUB",
                faceAfter = faceAfter
            )
        }
        payments.sortBy { it.payDate }

        val offerDates = offers.mapNotNull { it.date("offerdate") }.distinct().sorted()
        return IssBondization(secid, initial, payments, offerDates)
    }

    suspend fun fxSpot(): Map<String, BigDecimal> {
        val out = LinkedHashMap<String, BigDecimal>()
        var error: Exception? = null
        for ((currency, secid) in FX_PAIRS) {
            try {
                val rate = fetchFx(secid)
                if (rate != null) out[currency] = rate
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e
            }
        }
        if (out.isEmpty() && error != null) throw error
        return out
    }

    private suspend fun fetchFx(secid: String): BigDecimal? {
        val url = Urls.build(
            host,
            "iss/engines/currency/markets/selt/boards/CETS/securities/$secid.json",
            listOf("iss.meta" to "off", "iss.only" to "marketdata")
        )
        val row = IssJson.parse(http.getString(url))["marketdata"]?.rows()?.firstOrNull() ?: return null
        return pos(row.dec("last"))
            ?: pos(row.dec("lcurrentprice"))
            ?: pos(row.dec("marketprice"))
            ?: pos(row.dec("waprice"))
    }

    private class Candidate(val spec: BoardSpec, val traded: Boolean, val primary: Boolean)

    private class Located(val specs: List<BoardSpec>, val fallback: IssSecurity?)

    private suspend fun locate(secid: String): Located {
        val url = Urls.build(
            host,
            "iss/securities/$secid.json",
            listOf("iss.meta" to "off", "iss.only" to "description,boards")
        )
        val tables = IssJson.parse(http.getString(url))
        val candidates = ArrayList<Candidate>()
        var primaryBoard: String? = null
        var boardCurrency: String? = null
        for (r in tables["boards"]?.rows().orEmpty()) {
            val id = r.str("boardid")
            val primary = r.int("is_primary") == 1
            if (primary && primaryBoard == null) {
                primaryBoard = id
                boardCurrency = normalizeIssCurrency(r.str("currencyid"))
            }
            val spec = IssBoards.byBoard(id) ?: continue
            candidates += Candidate(spec, r.int("is_traded") == 1, primary)
        }
        val specs = candidates
            .sortedWith(compareByDescending<Candidate> { it.traded }.thenByDescending { it.primary })
            .map { it.spec }
        return Located(specs, describe(tables, secid, primaryBoard, boardCurrency))
    }

    private fun describe(
        tables: Map<String, IssTable>,
        secid: String,
        primaryBoard: String?,
        boardCurrency: String?
    ): IssSecurity? {
        val table = tables["description"] ?: return null
        val map = HashMap<String, String>()
        for (r in table.rows()) {
            val key = r.str("name")
            val value = r.str("value")
            if (key != null && value != null) map[key.uppercase()] = value
        }
        if (map.isEmpty()) return null
        val assetClass = inferClass(map["TYPE"], map["GROUP"])
        val name = map["NAME"] ?: map["SHORTNAME"] ?: secid
        val frequency = map["COUPONFREQUENCY"]?.toDoubleOrNull()
        val period = if (frequency != null && frequency > 0.0) (365.0 / frequency).roundToInt() else null
        return IssSecurity(
            secid = secid,
            board = primaryBoard ?: "TQBR",
            isin = map["ISIN"],
            name = name,
            shortName = map["SHORTNAME"] ?: name,
            assetClass = assetClass,
            currency = normalizeIssCurrency(map["FACEUNIT"]) ?: boardCurrency ?: "RUB",
            lotSize = 1,
            faceValue = if (assetClass.isBond) parseIssDecimal(map["FACEVALUE"]) else null,
            initialFace = if (assetClass.isBond) parseIssDecimal(map["INITIALFACEVALUE"]) else null,
            couponPeriod = if (assetClass.isBond) period else null,
            matDate = parseIssDate(map["MATDATE"]),
            offerDate = null,
            secType = map["TYPE"],
            traded = false
        )
    }

    private fun inferClass(type: String?, group: String?): AssetClass {
        val t = type.orEmpty().lowercase()
        val g = group.orEmpty().lowercase()
        return when {
            t.contains("ofz") -> AssetClass.BOND_OFZ
            t.contains("bond") || g.contains("bond") -> AssetClass.BOND_CORP
            t.contains("ppif") || t.contains("etf") || g.contains("etf") || g.contains("ppif") -> AssetClass.FUND
            t.contains("share") || t.contains("depositary") || g.contains("share") || g.endsWith("_dr") -> AssetClass.STOCK
            else -> AssetClass.OTHER
        }
    }

    private fun mapBoard(spec: BoardSpec, tables: Map<String, IssTable>): List<IssBoardRow> {
        val securities = tables["securities"] ?: return emptyList()
        val marketData = HashMap<String, IssRow>()
        for (r in tables["marketdata"]?.rows().orEmpty()) {
            val id = r.str("secid")
            if (id != null) marketData[id] = r
        }
        val out = ArrayList<IssBoardRow>(securities.size)
        for (row in securities.rows()) {
            val secid = row.str("secid") ?: continue
            out += IssBoardRow(toSecurity(spec, secid, row), toQuote(spec, secid, row, marketData[secid]))
        }
        return out
    }

    private fun toSecurity(spec: BoardSpec, secid: String, row: IssRow): IssSecurity {
        val faceUnit = normalizeIssCurrency(row.str("faceunit"))
        val currencyId = normalizeIssCurrency(row.str("currencyid"))
        val currency = if (spec.isBond) faceUnit ?: currencyId ?: "RUB" else currencyId ?: faceUnit ?: "RUB"
        val shortName = row.str("shortname") ?: row.str("secname") ?: secid
        val offer = row.date("offerdate") ?: row.date("buybackdate")
        return IssSecurity(
            secid = secid,
            board = row.str("boardid") ?: spec.board,
            isin = row.str("isin"),
            name = row.str("secname") ?: shortName,
            shortName = shortName,
            assetClass = spec.assetClass,
            currency = currency,
            lotSize = row.int("lotsize")?.takeIf { it > 0 } ?: 1,
            faceValue = if (spec.isBond) pos(row.dec("facevalue")) else null,
            initialFace = null,
            couponPeriod = if (spec.isBond) row.int("couponperiod")?.takeIf { it > 0 } else null,
            matDate = row.date("matdate"),
            offerDate = if (spec.isBond) offer else null,
            secType = row.str("sectype"),
            traded = true
        )
    }

    private fun toQuote(spec: BoardSpec, secid: String, sec: IssRow, md: IssRow?): MarketQuote {
        val prev = pos(sec.dec("prevlegalcloseprice")) ?: pos(sec.dec("prevprice"))
        val last = if (md == null) {
            null
        } else {
            pos(md.dec("last"))
                ?: pos(md.dec("lcurrentprice"))
                ?: pos(md.dec("marketprice"))
                ?: pos(md.dec("waprice"))
        }
        val accrued = if (spec.isBond) sec.dec("accruedint")?.takeIf { it.signum() >= 0 } else null
        val yieldPct = if (spec.isBond) {
            md?.dbl("yield") ?: md?.dbl("yieldatwap") ?: sec.dbl("yieldatprevwaprice")
        } else {
            null
        }
        return MarketQuote(
            secid = secid,
            board = sec.str("boardid") ?: spec.board,
            last = last,
            prevClose = prev,
            accruedPerUnit = accrued,
            yieldPct = yieldPct,
            tradeTime = parseIssDateTimeMillis(md?.str("systime")),
            isPercentOfFace = spec.isBond
        )
    }

    private fun pos(value: BigDecimal?): BigDecimal? =
        if (value != null && value.signum() > 0) value else null

    private fun validSecid(secid: String): Boolean = SECID_PATTERN.matches(secid)

    private fun iso(epochDay: Int): String = LocalDate.ofEpochDay(epochDay.toLong()).toString()

    private companion object {
        val SECID_PATTERN = Regex("[A-Za-z0-9._-]{1,30}")
        val HUNDRED: BigDecimal = BigDecimal(100)
        val MIN_FACE: BigDecimal = BigDecimal("0.005")
        const val PAGE_SIZE = 100
        const val MAX_PAGES = 120
        val FX_PAIRS: Map<String, String> = linkedMapOf(
            "USD" to "USD000UTSTOM",
            "EUR" to "EUR_RUB__TOM",
            "CNY" to "CNYRUB_TOM",
            "HKD" to "HKDRUB_TOM"
        )
    }
}
