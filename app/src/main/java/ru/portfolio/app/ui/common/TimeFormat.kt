package ru.portfolio.app.ui.common

import java.time.LocalDate
import java.time.Period

/** Русское склонение: 1 год, 2 года, 5 лет. */
fun ruPlural(n: Int, one: String, few: String, many: String): String {
    val m100 = n % 100
    val m10 = n % 10
    return when {
        m100 in 11..14 -> many
        m10 == 1 -> one
        m10 in 2..4 -> few
        else -> many
    }
}

/** Начало периода в epoch day: [months] месяцев назад; 0 или меньше — весь период. */
fun periodStartEpochDay(months: Int, today: LocalDate): Int =
    if (months <= 0) Int.MIN_VALUE else today.minusMonths(months.toLong()).toEpochDay().toInt()

/**
 * Оставшееся время до [target]: «1 год 4 месяца», «3 месяца», «меньше месяца».
 * Возвращает null, если срок уже наступил.
 */
fun remainingText(today: LocalDate, target: LocalDate): String? {
    if (!target.isAfter(today)) return null
    val p = Period.between(today, target)
    val parts = buildList {
        if (p.years > 0) add("${p.years} ${ruPlural(p.years, "год", "года", "лет")}")
        if (p.months > 0) add("${p.months} ${ruPlural(p.months, "месяц", "месяца", "месяцев")}")
    }
    return parts.joinToString(" ").ifEmpty { "меньше месяца" }
}
