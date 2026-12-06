package ru.portfolio.app.domain.calc

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException

val Int.asLocalDate: LocalDate get() = LocalDate.ofEpochDay(this.toLong())

val LocalDate.asEpochDay: Int get() = this.toEpochDay().toInt()

object DateUtils {
    val MOSCOW: ZoneId = ZoneId.of("Europe/Moscow")

    private const val SESSION_OPEN_MIN = 9 * 60 + 50
    private const val SESSION_CLOSE_MIN = 18 * 60 + 50

    fun epochDayOf(ts: Long): Int =
        Instant.ofEpochMilli(ts).atZone(MOSCOW).toLocalDate().toEpochDay().toInt()

    fun today(nowMillis: Long = System.currentTimeMillis()): Int = epochDayOf(nowMillis)

    fun startOfDayMillis(epochDay: Int): Long =
        epochDay.asLocalDate.atStartOfDay(MOSCOW).toInstant().toEpochMilli()

    fun dayOfWeek(epochDay: Int): DayOfWeek = epochDay.asLocalDate.dayOfWeek

    /** 1970-01-01 был четвергом: при понедельник = 0 индекс (d + 3) mod 7. */
    fun isWeekend(epochDay: Int): Boolean = Math.floorMod(epochDay + 3, 7) >= 5

    fun isBusinessDay(epochDay: Int): Boolean = !isWeekend(epochDay)

    /** Ближайший рабочий день, не раньше d. */
    fun nextBusinessDay(d: Int): Int {
        var x = d
        while (isWeekend(x)) x++
        return x
    }

    /** Ближайший рабочий день, не позже d. */
    fun prevBusinessDay(d: Int): Int {
        var x = d
        while (isWeekend(x)) x--
        return x
    }

    fun addBusinessDays(d: Int, n: Int): Int {
        var x = d
        var left = kotlin.math.abs(n)
        val step = if (n >= 0) 1 else -1
        while (left > 0) {
            x += step
            if (!isWeekend(x)) left--
        }
        return x
    }

    /** Расчётная дата T+1 по умолчанию. */
    fun settleDate(tradeDate: Int): Int = addBusinessDays(tradeDate, 1)

    fun daysBetween(from: Int, to: Int): Int = to - from

    /** Доля года по ACT/365. */
    fun yearsAct365(from: Int, to: Int): Double = (to - from) / 365.0

    fun addMonths(d: Int, months: Int): Int =
        d.asLocalDate.plusMonths(months.toLong()).asEpochDay

    fun addYears(d: Int, years: Int): Int =
        d.asLocalDate.plusYears(years.toLong()).asEpochDay

    fun startOfMonth(d: Int): Int = d.asLocalDate.withDayOfMonth(1).asEpochDay

    fun endOfMonth(d: Int): Int {
        val date = d.asLocalDate
        return date.withDayOfMonth(date.lengthOfMonth()).asEpochDay
    }

    fun yearOf(d: Int): Int = d.asLocalDate.year

    fun monthOf(d: Int): Int = d.asLocalDate.monthValue

    fun of(year: Int, month: Int, day: Int): Int =
        LocalDate.of(year, month, day).asEpochDay

    fun parseIso(text: String?): Int? {
        if (text.isNullOrBlank()) return null
        return try {
            LocalDate.parse(text.trim().take(10)).asEpochDay
        } catch (e: DateTimeParseException) {
            null
        }
    }

    fun minutesOfDayMoscow(ts: Long): Int {
        val t = Instant.ofEpochMilli(ts).atZone(MOSCOW).toLocalTime()
        return t.hour * 60 + t.minute
    }

    /** Основная сессия MOEX: будни 09:50–18:50 MSK (без производственного календаря). */
    fun isSessionOpen(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val day = epochDayOf(nowMillis)
        if (isWeekend(day)) return false
        val m = minutesOfDayMoscow(nowMillis)
        return m in SESSION_OPEN_MIN until SESSION_CLOSE_MIN
    }

    /** true, если после последнего закрытия сессии данные ещё не обновлялись. */
    fun isStale(updatedAt: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val lastClose = lastSessionCloseMillis(nowMillis)
        return updatedAt < lastClose
    }

    fun lastSessionCloseMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        var day = epochDayOf(nowMillis)
        val m = minutesOfDayMoscow(nowMillis)
        if (isWeekend(day) || m < SESSION_CLOSE_MIN) {
            day = prevBusinessDay(if (isWeekend(day)) day else day - 1)
        }
        return startOfDayMillis(day) + SESSION_CLOSE_MIN * 60_000L
    }
}
