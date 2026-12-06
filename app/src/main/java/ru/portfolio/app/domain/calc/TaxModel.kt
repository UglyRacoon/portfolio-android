package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.Money
import java.math.BigDecimal

data class TaxBracket(
    val upToMinor: Long?,
    val rate: BigDecimal
)

data class TaxSettings(
    val dividendRate: BigDecimal = BigDecimal("0.13"),
    val couponRate: BigDecimal = BigDecimal("0.13"),
    val progressive: Boolean = false,
    val highRate: BigDecimal = BigDecimal("0.15"),
    val thresholdMinor: Long = 240_000_000L
) {
    /** Упрощённая шкала для прогноза: базовая ставка до порога, повышенная свыше. */
    fun brackets(base: BigDecimal): List<TaxBracket> =
        if (progressive) {
            listOf(TaxBracket(thresholdMinor, base), TaxBracket(null, highRate))
        } else {
            listOf(TaxBracket(null, base))
        }

    companion object {
        val DEFAULT = TaxSettings()
    }
}

object TaxModel {

    fun taxMinor(grossMinor: Long, rate: BigDecimal): Long {
        if (grossMinor <= 0L) return 0L
        return Money.mulMinor(grossMinor, rate)
    }

    fun netMinor(grossMinor: Long, rate: BigDecimal): Long =
        grossMinor - taxMinor(grossMinor, rate)

    /** Налог с прироста дохода при уже накопленном годовом доходе. */
    fun taxOnIncrement(brackets: List<TaxBracket>, alreadyMinor: Long, incomeMinor: Long): Long {
        if (incomeMinor <= 0L || brackets.isEmpty()) return 0L
        var remaining = incomeMinor
        var cursor = alreadyMinor.coerceAtLeast(0L)
        var tax = BigDecimal.ZERO
        for (bracket in brackets) {
            val upper = bracket.upToMinor ?: Long.MAX_VALUE
            if (cursor >= upper) continue
            val room = upper - cursor
            val part = if (room < remaining) room else remaining
            tax = tax.add(Money.fromMinor(part).multiply(bracket.rate, Money.MC))
            cursor += part
            remaining -= part
            if (remaining == 0L) break
        }
        if (remaining > 0L) {
            tax = tax.add(Money.fromMinor(remaining).multiply(brackets.last().rate, Money.MC))
        }
        return Money.toMinor(tax)
    }

    fun dividendTaxMinor(
        grossMinor: Long,
        settings: TaxSettings,
        ytdIncomeMinor: Long = 0L
    ): Long = taxOnIncrement(settings.brackets(settings.dividendRate), ytdIncomeMinor, grossMinor)

    fun couponTaxMinor(
        grossMinor: Long,
        settings: TaxSettings,
        ytdIncomeMinor: Long = 0L
    ): Long = taxOnIncrement(settings.brackets(settings.couponRate), ytdIncomeMinor, grossMinor)

    fun dividendNetMinor(grossMinor: Long, settings: TaxSettings, ytdIncomeMinor: Long = 0L): Long =
        grossMinor - dividendTaxMinor(grossMinor, settings, ytdIncomeMinor)

    fun couponNetMinor(grossMinor: Long, settings: TaxSettings, ytdIncomeMinor: Long = 0L): Long =
        grossMinor - couponTaxMinor(grossMinor, settings, ytdIncomeMinor)

    /** Средняя ставка для проекций: доля налога в годовом доходе. */
    fun effectiveRate(settings: TaxSettings, annualIncomeMinor: Long, forCoupon: Boolean = false): Double {
        if (annualIncomeMinor <= 0L) {
            val base = if (forCoupon) settings.couponRate else settings.dividendRate
            return base.toDouble()
        }
        val base = if (forCoupon) settings.couponRate else settings.dividendRate
        val tax = taxOnIncrement(settings.brackets(base), 0L, annualIncomeMinor)
        return tax.toDouble() / annualIncomeMinor.toDouble()
    }
}
