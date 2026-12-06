package ru.portfolio.app.data.db

import ru.portfolio.app.domain.calc.FxPoint
import ru.portfolio.app.domain.model.AssetClass
import ru.portfolio.app.domain.model.BondPayment
import ru.portfolio.app.domain.model.BondPaymentKind
import ru.portfolio.app.domain.model.CorporateAction
import ru.portfolio.app.domain.model.CorporateActionType
import ru.portfolio.app.domain.model.DividendEvent
import ru.portfolio.app.domain.model.DividendSource
import ru.portfolio.app.domain.model.DividendStatus
import ru.portfolio.app.domain.model.Instrument
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.domain.model.OperationSource
import ru.portfolio.app.domain.model.OperationType
import ru.portfolio.app.domain.model.Quote
import ru.portfolio.app.domain.model.SeriesPoint
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.UUID

private inline fun <reified T : Enum<T>> parseEnum(name: String?): T? =
    enumValues<T>().firstOrNull { it.name == name }

object Fingerprints {

    fun compute(
        accountId: Long,
        date: Int,
        type: OperationType,
        secid: String?,
        qty: BigDecimal?,
        price: BigDecimal?,
        amountMinor: Long,
        index: Int
    ): String {
        val raw = listOf(
            accountId.toString(),
            date.toString(),
            type.name,
            secid.orEmpty(),
            normalize(qty),
            normalize(price),
            amountMinor.toString()
        ).joinToString("|") + "|#" + index
        return sha1(raw)
    }

    fun random(): String = "m-" + UUID.randomUUID().toString()

    private fun normalize(value: BigDecimal?): String {
        if (value == null) return ""
        return if (value.signum() == 0) "0" else value.stripTrailingZeros().toPlainString()
    }

    private fun sha1(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    private const val HEX = "0123456789abcdef"
}

fun Instrument.toEntity(): InstrumentEntity = InstrumentEntity(
    id = id,
    secid = secid,
    isin = isin,
    name = name,
    shortName = shortName,
    assetClass = assetClass.name,
    board = board,
    currency = currency,
    lotSize = lotSize,
    faceValue = faceValue,
    initialFace = initialFace,
    couponPeriod = couponPeriod,
    matDate = matDate,
    offerDate = offerDate,
    sector = sector,
    hidden = hidden
)

fun InstrumentEntity.toDomain(): Instrument = Instrument(
    id = id,
    secid = secid,
    isin = isin,
    name = name,
    shortName = shortName,
    assetClass = parseEnum<AssetClass>(assetClass) ?: AssetClass.OTHER,
    board = board,
    currency = currency,
    lotSize = lotSize,
    faceValue = faceValue,
    initialFace = initialFace,
    couponPeriod = couponPeriod,
    matDate = matDate,
    offerDate = offerDate,
    sector = sector,
    hidden = hidden
)

fun Operation.toEntity(fingerprint: String, batchId: Long? = null): OperationEntity = OperationEntity(
    id = id,
    accountId = accountId,
    instrumentId = instrumentId,
    type = type.name,
    tradeDate = tradeDate,
    settleDate = settleDate,
    ts = ts,
    qty = qty,
    price = price,
    amountMinor = amountMinor,
    accruedMinor = accruedMinor,
    feeMinor = feeMinor,
    taxMinor = taxMinor,
    currency = currency,
    ratioNum = ratioNum,
    ratioDen = ratioDen,
    transferGroup = transferGroup,
    externalId = externalId,
    fingerprint = fingerprint,
    batchId = batchId,
    source = source.name,
    note = note
)

fun OperationEntity.toDomainOrNull(): Operation? {
    val opType = parseEnum<OperationType>(type) ?: return null
    return Operation(
        id = id,
        accountId = accountId,
        instrumentId = instrumentId,
        type = opType,
        tradeDate = tradeDate,
        settleDate = settleDate,
        ts = ts,
        qty = qty,
        price = price,
        amountMinor = amountMinor,
        accruedMinor = accruedMinor,
        feeMinor = feeMinor,
        taxMinor = taxMinor,
        currency = currency,
        ratioNum = ratioNum,
        ratioDen = ratioDen,
        transferGroup = transferGroup,
        externalId = externalId,
        source = parseEnum<OperationSource>(source) ?: OperationSource.MANUAL,
        note = note
    )
}

fun List<OperationEntity>.toDomainOperations(): List<Operation> = mapNotNull { it.toDomainOrNull() }

fun CorporateAction.toEntity(): CorporateActionEntity = CorporateActionEntity(
    id = id,
    instrumentId = instrumentId,
    exDate = exDate,
    type = type.name,
    num = num,
    den = den,
    newInstrumentId = newInstrumentId,
    source = source
)

fun CorporateActionEntity.toDomainOrNull(): CorporateAction? {
    val actionType = parseEnum<CorporateActionType>(type) ?: return null
    return CorporateAction(
        id = id,
        instrumentId = instrumentId,
        exDate = exDate,
        type = actionType,
        num = num,
        den = den,
        newInstrumentId = newInstrumentId,
        source = source
    )
}

fun List<CorporateActionEntity>.toDomainActions(): List<CorporateAction> = mapNotNull { it.toDomainOrNull() }

fun Quote.toEntity(): QuoteEntity = QuoteEntity(
    instrumentId = instrumentId,
    last = last,
    prevClose = prevClose,
    accruedPerUnit = accruedPerUnit,
    yieldPct = yieldPct,
    tradeTime = tradeTime,
    updatedAt = updatedAt,
    source = source
)

fun QuoteEntity.toDomain(): Quote = Quote(
    instrumentId = instrumentId,
    last = last,
    prevClose = prevClose,
    accruedPerUnit = accruedPerUnit,
    yieldPct = yieldPct,
    tradeTime = tradeTime,
    updatedAt = updatedAt,
    source = source
)

fun DividendEvent.toEntity(): DividendEventEntity = DividendEventEntity(
    id = id,
    instrumentId = instrumentId,
    recordDate = recordDate,
    payDate = payDate,
    perShare = perShare,
    currency = currency,
    status = status.name,
    source = source.name
)

fun DividendEventEntity.toDomain(): DividendEvent = DividendEvent(
    id = id,
    instrumentId = instrumentId,
    recordDate = recordDate,
    payDate = payDate,
    perShare = perShare,
    currency = currency,
    status = parseEnum<DividendStatus>(status) ?: DividendStatus.PAID,
    source = parseEnum<DividendSource>(source) ?: DividendSource.ISS
)

fun BondPayment.toEntity(): BondPaymentEntity = BondPaymentEntity(
    id = id,
    instrumentId = instrumentId,
    kind = kind.name,
    payDate = payDate,
    recordDate = recordDate,
    perBond = perBond,
    currency = currency,
    faceAfter = faceAfter,
    isEstimated = isEstimated
)

fun BondPaymentEntity.toDomainOrNull(): BondPayment? {
    val paymentKind = parseEnum<BondPaymentKind>(kind) ?: return null
    return BondPayment(
        id = id,
        instrumentId = instrumentId,
        kind = paymentKind,
        payDate = payDate,
        recordDate = recordDate,
        perBond = perBond,
        currency = currency,
        faceAfter = faceAfter,
        isEstimated = isEstimated
    )
}

fun List<BondPaymentEntity>.toDomainPayments(): List<BondPayment> = mapNotNull { it.toDomainOrNull() }

fun FxRateEntity.toPoint(): FxPoint = FxPoint(currency = currency, date = date, rate = rate)

fun PriceHistoryEntity.toPoint(): SeriesPoint = SeriesPoint(date = date, value = close)

fun List<PriceHistoryEntity>.toSeries(): List<SeriesPoint> = map { it.toPoint() }

fun List<PriceHistoryEntity>.toSeriesByInstrument(): Map<Long, List<SeriesPoint>> =
    groupBy({ it.instrumentId }, { it.toPoint() })
