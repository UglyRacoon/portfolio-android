package ru.portfolio.app.domain.model

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

object Cur {
    const val RUB = "RUB"
    const val USD = "USD"
    const val EUR = "EUR"
    const val CNY = "CNY"
    const val HKD = "HKD"
    const val GBP = "GBP"
    const val CHF = "CHF"
    const val KZT = "KZT"
    const val TRY = "TRY"

    fun normalize(code: String?): String {
        val c = code?.trim()?.uppercase().orEmpty()
        return when (c) {
            "", "RUR", "SUR", "РУБ", "РУБ.", "₽", "RUB000UTSTOM" -> RUB
            "US$", "$", "USD000UTSTOM", "USD000000TOD" -> USD
            "€", "EUR_RUB__TOM", "EUR000UTSTOM" -> EUR
            "CNY000UTSTOM", "ЮАНЬ", "RMB" -> CNY
            else -> c
        }
    }

    fun symbol(code: String): String = when (code) {
        RUB -> "₽"
        USD -> "$"
        EUR -> "€"
        CNY -> "¥"
        GBP -> "£"
        else -> code
    }
}

object Money {
    val MC: MathContext = MathContext.DECIMAL128
    val HUNDRED: BigDecimal = BigDecimal(100)

    fun toMinor(amount: BigDecimal): Long =
        amount.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()

    fun fromMinor(minor: Long): BigDecimal = BigDecimal.valueOf(minor, 2)

    fun toDouble(minor: Long): Double = minor / 100.0

    fun ofDouble(rub: Double): Long = Math.round(rub * 100.0)

    fun mulMinor(minor: Long, factor: BigDecimal): Long =
        toMinor(fromMinor(minor).multiply(factor, MC))

    fun ratioMinor(total: Long, part: BigDecimal, whole: BigDecimal): Long {
        if (whole.signum() == 0) return 0L
        val share = part.divide(whole, MC)
        return toMinor(fromMinor(total).multiply(share, MC))
    }

    /** Делит сумму пропорционально весам; последний элемент получает остаток, Σ == total. */
    fun allocate(total: Long, weights: List<BigDecimal>): List<Long> {
        if (weights.isEmpty()) return emptyList()
        val sum = weights.fold(BigDecimal.ZERO) { acc, w -> acc.add(w) }
        val result = ArrayList<Long>(weights.size)
        var used = 0L
        for (i in weights.indices) {
            if (i == weights.lastIndex) {
                result.add(total - used)
            } else {
                val part = if (sum.signum() == 0) 0L else ratioMinor(total, weights[i], sum)
                result.add(part)
                used += part
            }
        }
        return result
    }

    /** Разбор числа в русской и английской записи: «1 234,56», «1,234.56», «−5». */
    fun parse(text: String?): BigDecimal? {
        if (text == null) return null
        var s = text.trim()
        if (s.isEmpty()) return null
        s = s.replace('\u2212', '-').replace('\u2013', '-')
        s = s.filter { it.isDigit() || it == ',' || it == '.' || it == '-' || it == '+' }
        if (s.isEmpty() || s == "-" || s == "+") return null
        val lastComma = s.lastIndexOf(',')
        val lastDot = s.lastIndexOf('.')
        s = when {
            lastComma >= 0 && lastDot >= 0 ->
                if (lastComma > lastDot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
            lastComma >= 0 -> if (s.count { it == ',' } > 1) s.replace(",", "") else s.replace(',', '.')
            s.count { it == '.' } > 1 -> s.replace(".", "")
            else -> s
        }
        return s.toBigDecimalOrNull()
    }
}

fun BigDecimal.mul(other: BigDecimal): BigDecimal = this.multiply(other, Money.MC)

fun BigDecimal.quot(other: BigDecimal): BigDecimal = this.divide(other, Money.MC)

fun BigDecimal.isZero(): Boolean = this.signum() == 0

fun BigDecimal.isPositive(): Boolean = this.signum() > 0

fun BigDecimal.isNegative(): Boolean = this.signum() < 0

fun BigDecimal.minOf(other: BigDecimal): BigDecimal = if (this <= other) this else other

fun BigDecimal.maxOf(other: BigDecimal): BigDecimal = if (this >= other) this else other

fun Long.toRubles(): BigDecimal = Money.fromMinor(this)

fun BigDecimal.toMinor(): Long = Money.toMinor(this)
