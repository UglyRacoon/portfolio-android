package ru.portfolio.app.data.repo

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.portfolio.app.data.db.AccountEntity
import ru.portfolio.app.data.db.AppDatabase
import ru.portfolio.app.data.db.Fingerprints
import ru.portfolio.app.data.db.GoalEntity
import ru.portfolio.app.data.db.ImportBatchEntity
import ru.portfolio.app.data.db.PortfolioEntity
import ru.portfolio.app.data.db.toDomainOperations
import ru.portfolio.app.data.db.toEntity
import ru.portfolio.app.domain.model.AccountKind
import ru.portfolio.app.domain.model.Broker
import ru.portfolio.app.domain.model.Operation

class PortfolioRepository(private val db: AppDatabase) {

    fun observePortfolios(): Flow<List<PortfolioEntity>> = db.portfolioDao().observeAll()

    fun observeAccounts(): Flow<List<AccountEntity>> = db.accountDao().observeAll()

    suspend fun portfolios(): List<PortfolioEntity> = db.portfolioDao().getAll()

    suspend fun accounts(portfolioId: Long): List<AccountEntity> = db.accountDao().getByPortfolio(portfolioId)

    suspend fun createPortfolio(
        name: String,
        baseCurrency: String = "RUB",
        now: Long = System.currentTimeMillis()
    ): Long {
        val order = db.portfolioDao().maxSortOrder() + 1
        return db.portfolioDao().insert(
            PortfolioEntity(
                name = name.trim().ifEmpty { "Портфель" },
                baseCurrency = baseCurrency,
                sortOrder = order,
                createdAt = now
            )
        )
    }

    suspend fun renamePortfolio(id: Long, name: String) {
        val p = db.portfolioDao().getById(id) ?: return
        db.portfolioDao().update(p.copy(name = name.trim().ifEmpty { p.name }))
    }

    suspend fun setArchived(id: Long, archived: Boolean) {
        val p = db.portfolioDao().getById(id) ?: return
        db.portfolioDao().update(p.copy(archived = archived))
    }

    suspend fun deletePortfolio(id: Long) = db.portfolioDao().delete(id)

    suspend fun ensureDefaults() {
        if (db.portfolioDao().count() > 0) return
        val id = createPortfolio("Основной")
        addAccount(id, "Брокерский счёт", Broker.OTHER, AccountKind.BROKER)
    }

    suspend fun addAccount(
        portfolioId: Long,
        name: String,
        broker: Broker,
        kind: AccountKind,
        externalId: String? = null
    ): Long = db.accountDao().insert(
        AccountEntity(
            portfolioId = portfolioId,
            name = name.trim().ifEmpty { "Счёт" },
            broker = broker.name,
            kind = kind.name,
            externalId = externalId
        )
    )

    suspend fun findOrCreateAccount(
        portfolioId: Long,
        broker: Broker,
        externalId: String?,
        name: String,
        kind: AccountKind
    ): Long {
        if (externalId != null) {
            db.accountDao().findByExternalId(externalId, broker.name)?.let { return it.id }
        }
        return addAccount(portfolioId, name, broker, kind, externalId)
    }

    suspend fun updateAccount(account: AccountEntity) = db.accountDao().update(account)

    suspend fun deleteAccount(id: Long) {
        invalidate(id)
        db.accountDao().delete(id)
    }

    fun observeOperations(portfolioId: Long?): Flow<List<Operation>> =
        (if (portfolioId == null) db.operationDao().observeAll() else db.operationDao().observeByPortfolio(portfolioId))
            .map { it.toDomainOperations() }

    fun observeInstrumentOperations(instrumentId: Long): Flow<List<Operation>> =
        db.operationDao().observeByInstrument(instrumentId).map { it.toDomainOperations() }

    suspend fun operations(portfolioId: Long?): List<Operation> =
        (if (portfolioId == null) db.operationDao().getAll() else db.operationDao().getByPortfolio(portfolioId))
            .toDomainOperations()

    suspend fun insertOperation(
        op: Operation,
        fingerprint: String = Fingerprints.random(),
        batchId: Long? = null
    ): Long {
        val id = db.operationDao().insert(op.toEntity(fingerprint, batchId).copy(id = 0))
        if (id > 0) invalidate(op.accountId)
        return id
    }

    suspend fun insertOperations(items: List<Pair<Operation, String>>, batchId: Long?): Int {
        if (items.isEmpty()) return 0
        val ids = db.operationDao().insertAll(items.map { (op, fp) -> op.toEntity(fp, batchId).copy(id = 0) })
        items.map { it.first.accountId }.distinct().forEach { invalidate(it) }
        return ids.count { it > 0 }
    }

    suspend fun updateOperation(op: Operation): Boolean {
        val old = db.operationDao().getById(op.id) ?: return false
        db.operationDao().update(op.toEntity(old.fingerprint, old.batchId))
        invalidate(old.accountId)
        if (op.accountId != old.accountId) invalidate(op.accountId)
        return true
    }

    suspend fun deleteOperation(id: Long): Int {
        val e = db.operationDao().getById(id) ?: return 0
        val group = e.transferGroup
        val n = if (group != null) db.operationDao().deleteByTransferGroup(group) else {
            db.operationDao().deleteById(id)
            1
        }
        invalidate(e.accountId)
        return n
    }

    fun observeGoal(portfolioId: Long): Flow<GoalEntity?> = db.goalDao().observe(portfolioId)

    suspend fun saveGoal(goal: GoalEntity) = db.goalDao().upsert(goal)

    suspend fun deleteGoal(portfolioId: Long) = db.goalDao().delete(portfolioId)

    fun observeBatches(): Flow<List<ImportBatchEntity>> = db.importBatchDao().observeAll()

    suspend fun rollbackImport(batchId: Long): Int {
        val batch = db.importBatchDao().getById(batchId)
        val removed = db.rollbackImport(batchId)
        if (batch != null) invalidate(batch.accountId)
        return removed
    }

    private suspend fun invalidate(accountId: Long) {
        val pid = db.accountDao().getById(accountId)?.portfolioId ?: return
        db.snapshotDao().deleteFor(pid)
    }
}
