package ru.portfolio.app.data.repo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import ru.portfolio.app.data.db.*
import ru.portfolio.app.data.net.*
import ru.portfolio.app.data.prefs.SettingsStore
import ru.portfolio.app.domain.model.AssetClass
import ru.portfolio.app.domain.model.DividendSource
import ru.portfolio.app.domain.model.DividendStatus
import ru.portfolio.app.domain.model.SeriesPoint

class StepOutcome(val done: Int = 0, val failed: Int = 0, val error: String? = null)

class MarketRepository(
    private val db: AppDatabase,
    private val iss: IssClient,
    private val cbr: CbrClient,
    private val smartLab: SmartLabClient,
    private val settings: SettingsStore
) {
    private val gate = Semaphore(2)

    suspend fun markOk(key: String, now: Long) {
        db.syncStateDao().upsert(SyncStateEntity(key, now, null))
    }

    suspend fun markError(key: String, message: String?, now: Long) {
        val ok = db.syncStateDao().get(key)?.lastOkAt
        db.syncStateDao().upsert(SyncStateEntity(key, ok, (message ?: "Ошибка").take(300)))
    }

    suspend fun due(key: String, ttlMs: Long, now: Long): Boolean {
        val at = db.syncStateDao().get(key)?.lastOkAt ?: return true
        return now - at >= ttlMs
    }

    private suspend fun <T> limited(items: List<T>, block: suspend (T) -> Unit): StepOutcome {
        var failed = 0
        var firstError: String? = null
        val lock = Mutex()
        coroutineScope {
            items.map { item ->
                async {
                    gate.withPermit {
                        try {
                            block(item)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            lock.withLock {
                                failed++
                                if (firstError == null) firstError = e.message ?: e.javaClass.simpleName
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        return StepOutcome(items.size - failed, failed, firstError)
    }

    private suspend fun heldInstruments(): List<InstrumentEntity> {
        val ids = db.operationDao().usedInstrumentIds()
        if (ids.isEmpty()) return emptyList()
        return db.instrumentDao().getByIds(ids).filter { it.assetClass != AssetClass.INDEX.name }
    }

    private fun specFor(i: InstrumentEntity): BoardSpec? = IssBoards.byBoard(i.board) ?: when (i.assetClass) {
        AssetClass.STOCK.name -> IssBoards.TQBR
        AssetClass.FUND.name -> IssBoards.TQTF
        AssetClass.BOND_OFZ.name -> IssBoards.TQOB
        AssetClass.BOND_CORP.name -> IssBoards.TQCB
        else -> null
    }

    private suspend fun foreignCurrencies(): Set<String> {
        val set = HashSet<String>()
        db.operationDao().getAll().forEach { set += it.currency }
        heldInstruments().forEach { set += it.currency }
        return set.filter { it.isNotBlank() && it != "RUB" }.toSet()
    }

    private fun merge(old: InstrumentEntity, s: IssSecurity): InstrumentEntity = old.copy(
        isin = old.isin ?: s.isin,
        lotSize = s.lotSize,
        faceValue = s.faceValue ?: old.faceValue,
        initialFace = s.initialFace ?: old.initialFace,
        couponPeriod = s.couponPeriod ?: old.couponPeriod,
        matDate = s.matDate ?: old.matDate,
        offerDate = if (s.assetClass.isBond) s.offerDate else old.offerDate
    )

    private fun toQuoteEntity(id: Long, q: MarketQuote, now: Long) = QuoteEntity(
        instrumentId = id,
        last = q.last,
        prevClose = q.prevClose,
        accruedPerUnit = q.accruedPerUnit,
        yieldPct = q.yieldPct,
        tradeTime = q.tradeTime,
        updatedAt = now,
        source = "ISS"
    )

    suspend fun refreshQuotes(now: Long): StepOutcome {
        val bySpec = LinkedHashMap<BoardSpec, MutableList<InstrumentEntity>>()
        for (inst in heldInstruments()) {
            val spec = specFor(inst) ?: continue
            bySpec.getOrPut(spec) { ArrayList() }.add(inst)
        }
        if (bySpec.isEmpty()) return StepOutcome()
        val today = MarketClock.today(now)
        val quotes = ArrayList<QuoteEntity>()
        val outcome = limited(bySpec.keys.toList()) { spec ->
            val rows = iss.boardSnapshot(spec).associateBy { it.security.secid }
            val local = ArrayList<QuoteEntity>()
            for (inst in bySpec.getValue(spec)) {
                val matDate = inst.matDate
                val row = rows[inst.secid]
                    ?: (if (matDate == null || matDate >= today) softly { iss.securityOnBoard(spec, inst.secid) } else null)
                    ?: continue
                val merged = merge(inst, row.security)
                if (merged != inst) db.instrumentDao().update(merged)
                val q = row.quote ?: continue
                if (q.last == null && q.prevClose == null) continue
                local += toQuoteEntity(inst.id, q, now)
            }
            synchronized(quotes) { quotes.addAll(local) }
        }
        if (quotes.isNotEmpty()) db.quoteDao().upsertAll(quotes)
        if (foreignCurrencies().isNotEmpty()) {
            softly { iss.fxSpot() }?.takeIf { it.isNotEmpty() }?.let { settings.saveSpot(it) }
        }
        return outcome
    }

    suspend fun ensureIndexes(): Map<String, Long> {
        val dao = db.instrumentDao()
        val out = LinkedHashMap<String, Long>()
        for ((secid, name) in INDEXES) {
            val id = dao.findIdBySecid(secid) ?: dao.upsertBySecid(
                InstrumentEntity(
                    secid = secid,
                    name = name,
                    shortName = secid,
                    assetClass = AssetClass.INDEX.name,
                    board = "SNDX",
                    currency = "RUB",
                    hidden = true
                )
            )
            if (id > 0) out[secid] = id
        }
        return out
    }

    suspend fun indexSeries(secid: String): List<SeriesPoint> {
        val id = db.instrumentDao().findIdBySecid(secid) ?: return emptyList()
        return db.priceHistoryDao().getSeries(id).toSeries()
    }

    private class HistoryTask(
        val id: Long,
        val market: String,
        val board: String?,
        val secid: String,
        val firstDate: Int,
        val matDate: Int?
    )

    suspend fun refreshHistory(now: Long): StepOutcome {
        val today = MarketClock.today(now)
        val ops = db.operationDao().getAll()
        if (ops.isEmpty()) return StepOutcome()
        val firstById = HashMap<Long, Int>()
        for (o in ops) {
            val id = o.instrumentId ?: continue
            val cur = firstById[id]
            if (cur == null || o.tradeDate < cur) firstById[id] = o.tradeDate
        }
        val firstOverall = ops.minOf { it.tradeDate }
        val lastDates = db.priceHistoryDao().lastDates().associate { it.instrumentId to it.date }
        val tasks = ArrayList<HistoryTask>()
        for (inst in heldInstruments()) {
            val spec = specFor(inst) ?: continue
            tasks += HistoryTask(inst.id, spec.market, spec.board, inst.secid, firstById[inst.id] ?: firstOverall, inst.matDate)
        }
        for ((secid, id) in ensureIndexes()) tasks += HistoryTask(id, "index", null, secid, firstOverall, null)
        return limited(tasks) { t ->
            val last = lastDates[t.id]
            val mat = t.matDate
            if (mat != null && mat < today && last != null && last >= mat - 5) return@limited
            val from = if (last != null) last - 1 else t.firstDate - 7
            if (from > today) return@limited
            val points = iss.history(t.market, t.board, t.secid, from, today)
            if (points.isNotEmpty()) {
                db.priceHistoryDao().upsertAll(points.map { PriceHistoryEntity(t.id, it.date, it.close) })
            }
        }
    }

    suspend fun refreshFx(now: Long): StepOutcome {
        val currencies = foreignCurrencies()
        if (currencies.isEmpty()) return StepOutcome()
        val today = MarketClock.today(now)
        val first = db.operationDao().firstTradeDate() ?: (today - 365)
        val last = db.fxRateDao().lastDates().associate { it.currency to it.date }
        return limited(currencies.toList()) { c ->
            val from = last[c]?.let { it - 3 } ?: (first - 10)
            val rates = cbr.dynamic(c, from, today)
            if (rates.isNotEmpty()) {
                db.fxRateDao().upsertAll(rates.map { FxRateEntity(it.currency, it.date, it.rate, "CBR") })
            }
        }
    }

    suspend fun refreshBonds(now: Long, force: Boolean): StepOutcome {
        val today = MarketClock.today(now)
        val bonds = heldInstruments().filter {
            it.assetClass == AssetClass.BOND_OFZ.name || it.assetClass == AssetClass.BOND_CORP.name
        }
        return limited(bonds) { inst ->
            val key = "bond:" + inst.id
            if (!force && !due(key, BOND_TTL, now)) return@limited
            val b = iss.bondization(inst.secid) ?: return@limited
            if (b.payments.isNotEmpty()) {
                db.bondPaymentDao().replaceForInstrument(
                    inst.id,
                    b.payments.map {
                        BondPaymentEntity(
                            instrumentId = inst.id,
                            kind = it.kind.name,
                            payDate = it.payDate,
                            recordDate = it.recordDate,
                            perBond = it.perBond,
                            currency = it.currency,
                            faceAfter = it.faceAfter,
                            isEstimated = false
                        )
                    }
                )
            }
            val fresh = db.instrumentDao().getById(inst.id)
            if (fresh != null) {
                db.instrumentDao().update(
                    fresh.copy(
                        initialFace = b.initialFace ?: fresh.initialFace,
                        offerDate = b.offerDates.firstOrNull { it >= today } ?: fresh.offerDate
                    )
                )
            }
            markOk(key, now)
        }
    }

    suspend fun refreshDividends(now: Long, force: Boolean): StepOutcome {
        val today = MarketClock.today(now)
        val useSmartLab = settings.current.smartLabEnabled
        val items = heldInstruments().filter {
            it.assetClass == AssetClass.STOCK.name || it.assetClass == AssetClass.FUND.name
        }
        val dao = db.dividendDao()
        return limited(items) { inst ->
            val key = "div:" + inst.id
            if (!force && !due(key, DIVIDEND_TTL, now)) return@limited
            fun status(date: Int) = if (date > today) DividendStatus.ANNOUNCED.name else DividendStatus.PAID.name
            val fromIss = iss.dividends(inst.secid)
            if (fromIss.isNotEmpty()) {
                dao.deleteByInstrumentAndSource(inst.id, DividendSource.SMARTLAB.name)
                dao.replaceFromSource(
                    inst.id,
                    DividendSource.ISS.name,
                    fromIss.map {
                        DividendEventEntity(
                            instrumentId = inst.id,
                            recordDate = it.recordDate,
                            perShare = it.perShare,
                            currency = it.currency,
                            status = status(it.recordDate),
                            source = DividendSource.ISS.name
                        )
                    }
                )
            } else if (useSmartLab && inst.assetClass == AssetClass.STOCK.name) {
                val fromSl = smartLab.dividends(inst.secid)
                if (fromSl.isNotEmpty()) {
                    dao.replaceFromSource(
                        inst.id,
                        DividendSource.SMARTLAB.name,
                        fromSl.map {
                            DividendEventEntity(
                                instrumentId = inst.id,
                                recordDate = it.recordDate,
                                perShare = it.perShare,
                                currency = it.currency,
                                status = status(it.recordDate),
                                source = DividendSource.SMARTLAB.name
                            )
                        }
                    )
                }
            }
            markOk(key, now)
        }
    }

    suspend fun search(query: String): List<IssSearchHit> = iss.search(query)

    suspend fun ensureInstrument(secid: String): InstrumentEntity? {
        val id = secid.trim().uppercase()
        db.instrumentDao().getBySecid(id)?.let { return it }
        val row = softly { iss.resolve(id) } ?: return null
        return storeResolved(row)
    }

    suspend fun storeResolved(row: IssBoardRow): InstrumentEntity? {
        val s = row.security
        val old = db.instrumentDao().getBySecid(s.secid)
        val id = db.instrumentDao().upsertBySecid(
            InstrumentEntity(
                secid = s.secid,
                isin = s.isin,
                name = s.name,
                shortName = s.shortName,
                assetClass = s.assetClass.name,
                board = s.board,
                currency = s.currency,
                lotSize = s.lotSize,
                faceValue = s.faceValue,
                initialFace = s.initialFace,
                couponPeriod = s.couponPeriod,
                matDate = s.matDate,
                offerDate = s.offerDate,
                sector = old?.sector
            )
        )
        val q = row.quote
        if (id > 0 && q != null && (q.last != null || q.prevClose != null)) {
            db.quoteDao().upsert(toQuoteEntity(id, q, System.currentTimeMillis()))
        }
        return db.instrumentDao().getBySecid(s.secid)
    }

    private companion object {
        val INDEXES = listOf("IMOEX" to "Индекс МосБиржи", "MCFTR" to "Индекс МосБиржи полной доходности")
        const val BOND_TTL = 24L * 3_600_000L
        const val DIVIDEND_TTL = 12L * 3_600_000L
    }
}
