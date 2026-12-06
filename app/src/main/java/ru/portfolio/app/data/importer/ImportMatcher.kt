package ru.portfolio.app.data.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.portfolio.app.data.db.*
import ru.portfolio.app.domain.calc.*
import ru.portfolio.app.domain.model.*

data class Match(val instrumentId: Long?, val label: String?, val via: String?)

/**
 * Сопоставление строк отчёта с инструментами в локальной базе: ISIN, тикер (SECID), псевдоним.
 * Сетевой поиск подключается лямбдой remote (вызывается только при online = true).
 */
class ImportMatcher(
    private val db: AppDatabase,
    private val remote: (suspend (String) -> Long?)? = null
) {
    suspend fun resolve(rows: List<ParsedRow>, online: Boolean): List<Match> = withContext(Dispatchers.IO) {
        val cache = HashMap<String, Match>()
        rows.map { r ->
            if (!r.needsInstrument()) {
                Match(null, null, null)
            } else {
                cache.getOrPut(identityKey(r)) { lookup(r, online) }
            }
        }
    }

    suspend fun saveAliases(rows: List<PreviewRow>) = withContext(Dispatchers.IO) {
        val dao = db.aliasDao()
        for (pr in rows) {
            val id = pr.instrumentId ?: continue
            if (pr.via != "remote" && pr.via != "manual") continue
            for (k in aliasKeys(pr.row)) {
                runCatching { dao.upsert(InstrumentAliasEntity(alias = k, instrumentId = id)) }
            }
        }
    }

    private suspend fun lookup(r: ParsedRow, online: Boolean): Match {
        val instruments = db.instrumentDao()
        r.isin?.let { isin ->
            idOf(instruments.getByIsin(isin))?.let { return found(it, "isin") }
        }
        r.ticker?.let { t ->
            idOf(instruments.findIdBySecid(t.uppercase()))?.let { return found(it, "secid") }
        }
        val aliases = db.aliasDao()
        for (k in aliasKeys(r)) {
            idOf(aliases.find(k))?.let { return found(it, "alias") }
        }
        val rm = remote
        if (online && rm != null) {
            val queries = listOfNotNull(r.isin, r.ticker, r.name?.takeIf { it.isNotBlank() })
            for (q in queries) {
                val id = runCatching { rm(q) }.getOrNull()
                if (id != null) return found(id, "remote")
            }
        }
        return Match(null, null, null)
    }

    private suspend fun found(id: Long, via: String): Match {
        val e = runCatching { db.instrumentDao().getByIds(listOf(id)).firstOrNull() }.getOrNull()
        val label = e?.let { "${it.secid} · ${it.shortName}" }
        return Match(id, label, via)
    }

    private fun idOf(v: Any?): Long? = when (v) {
        is Long -> v
        is Int -> v.toLong()
        is InstrumentEntity -> v.id
        is InstrumentAliasEntity -> v.instrumentId
        else -> null
    }

    companion object {
        fun identityKey(r: ParsedRow): String =
            (r.isin ?: r.ticker ?: Parse.norm(r.name)).lowercase()

        fun aliasKeys(r: ParsedRow): List<String> = listOfNotNull(
            r.isin?.lowercase(),
            r.ticker?.lowercase(),
            Parse.norm(r.name).takeIf { it.isNotEmpty() }
        ).distinct()
    }
}
