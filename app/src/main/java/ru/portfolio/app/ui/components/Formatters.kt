package ru.portfolio.app.ui.components

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private const val NNBSP = '\u202F' // узкий неразрывный пробел: разделитель разрядов
private const val NBSP = '\u00A0'  // неразрывный пробел перед символом
private const val MINUS = '\u2212' // настоящий минус
private const val PLACEHOLDER = "—"

private val MonthShort = arrayOf(
    "янв", "фев", "мар", "апр", "мая", "июн",
    "июл", "авг", "сен", "окт", "ноя", "дек",
)

private fun groupThousands(digits: String): String {
    if (digits.length <= 3) return digits
    val sb = StringBuilder(digits.length + digits.length / 3)
    val first = digits.length % 3
    if (first > 0) sb.append(digits, 0, first)
    var i = first
    while (i < digits.length) {
        if (sb.isNotEmpty()) sb.append(NNBSP)
        sb.append(digits, i, i + 3)
        i += 3
    }
    return sb.toString()
}

private fun formatDecimal(value: BigDecimal, fractionDigits: Int, signed: Boolean): String {
    val rounded = value.setScale(fractionDigits.coerceAtLeast(0), RoundingMode.HALF_UP)
    val plain = rounded.abs().toPlainString()
    val dot = plain.indexOf('.')
    val intPart = if (dot < 0) plain else plain.substring(0, dot)
    val frac = if (dot < 0) "" else plain.substring(dot + 1)
    return buildString {
        when {
            rounded.signum() < 0 -> append(MINUS)
            signed && rounded.signum() > 0 -> append('+')
        }
        append(groupThousands(intPart))
        if (frac.isNotEmpty()) {
            append(',')
            append(frac)
        }
    }
}

// ---------------------------------------------------------------- Деньги

/** Деньги в копейках: 123456789 -> «1 234 567,89 ₽». */
fun formatMoney(
    kopecks: Long,
    withSymbol: Boolean = true,
    signed: Boolean = false,
    fractionDigits: Int = 2,
): String = formatMoney(BigDecimal.valueOf(kopecks, 2), withSymbol, signed, fractionDigits)

/** Деньги в рублях (BigDecimal). */
fun formatMoney(
    rubles: BigDecimal,
    withSymbol: Boolean = true,
    signed: Boolean = false,
    fractionDigits: Int = 2,
): String {
    val body = formatDecimal(rubles, fractionDigits, signed)
    return if (withSymbol) body + NBSP + "₽" else body
}

/** Деньги в рублях (Double). */
fun formatMoney(
    rubles: Double,
    withSymbol: Boolean = true,
    signed: Boolean = false,
    fractionDigits: Int = 2,
): String =
    if (!rubles.isFinite()) PLACEHOLDER
    else formatMoney(BigDecimal.valueOf(rubles), withSymbol, signed, fractionDigits)

// -------------------------------------------------------------- Проценты

/** Значение уже в процентах: 12.345 -> «12,35 %». */
fun formatPercent(
    percent: BigDecimal,
    fractionDigits: Int = 2,
    signed: Boolean = false,
): String = formatDecimal(percent, fractionDigits, signed) + NBSP + "%"

fun formatPercent(
    percent: Double,
    fractionDigits: Int = 2,
    signed: Boolean = false,
): String =
    if (!percent.isFinite()) PLACEHOLDER
    else formatPercent(BigDecimal.valueOf(percent), fractionDigits, signed)

// ------------------------------------------------------------ Количества

/** Количество без хвостовых нулей: 1250 -> «1 250», 0.5 -> «0,5». */
fun formatQuantity(quantity: BigDecimal, maxFractionDigits: Int = 6): String {
    var v = quantity.setScale(maxFractionDigits.coerceAtLeast(0), RoundingMode.HALF_UP)
        .stripTrailingZeros()
    if (v.scale() < 0) v = v.setScale(0)
    return formatDecimal(v, v.scale(), signed = false)
}

fun formatQuantity(quantity: Long): String =
    formatDecimal(BigDecimal.valueOf(quantity), 0, signed = false)

fun formatQuantity(quantity: Double, maxFractionDigits: Int = 6): String =
    if (!quantity.isFinite()) PLACEHOLDER
    else formatQuantity(BigDecimal.valueOf(quantity), maxFractionDigits)

// ----------------------------------------------------------------- Даты

/** «5 дек 2026». */
fun formatDate(date: LocalDate): String =
    "${date.dayOfMonth} ${MonthShort[date.monthValue - 1]} ${date.year}"

/** Дата из epoch millis в UTC (формат DatePicker). */
fun formatDate(epochMillisUtc: Long): String = formatDate(epochMillisUtc.utcMillisToLocalDate())

fun formatDateOrDash(date: LocalDate?): String = if (date == null) PLACEHOLDER else formatDate(date)

fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun Long.utcMillisToLocalDate(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

// ---------------------------------------------------------------- Разбор

/** Разбирает ввод пользователя: пробелы игнорируются, «,» и «.» — разделитель, «−» и «-» — минус. */
fun parseDecimalOrNull(text: String): BigDecimal? {
    val cleaned = buildString {
        for (c in text) {
            when {
                c in '0'..'9' -> append(c)
                c == ',' || c == '.' -> append('.')
                c == MINUS || c == '-' -> append('-')
            }
        }
    }
    return cleaned.toBigDecimalOrNull()
}

/** Ввод в рублях -> копейки. */
fun parseMoneyToKopecks(text: String): Long? {
    val d = parseDecimalOrNull(text) ?: return null
    return try {
        d.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
    } catch (e: ArithmeticException) {
        null
    }
}
