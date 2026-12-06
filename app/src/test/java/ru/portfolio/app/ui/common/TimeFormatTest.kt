package ru.portfolio.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.portfolio.app.domain.calc.GoalProjection
import java.time.LocalDate

class TimeFormatTest {

    private val today = LocalDate.of(2026, 12, 6)

    @Test
    fun ru_plural_forms() {
        assertEquals("год", ruPlural(1, "год", "года", "лет"))
        assertEquals("года", ruPlural(2, "год", "года", "лет"))
        assertEquals("лет", ruPlural(5, "год", "года", "лет"))
        assertEquals("лет", ruPlural(11, "год", "года", "лет"))
        assertEquals("год", ruPlural(21, "год", "года", "лет"))
        assertEquals("года", ruPlural(22, "год", "года", "лет"))
    }

    @Test
    fun remaining_one_year_four_months() {
        assertEquals("1 год 4 месяца", remainingText(today, LocalDate.of(2028, 4, 6)))
    }

    @Test
    fun remaining_months_only_and_less_than_month() {
        assertEquals("3 месяца", remainingText(today, LocalDate.of(2027, 3, 6)))
        assertEquals("меньше месяца", remainingText(today, LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun remaining_is_null_when_target_passed() {
        assertNull(remainingText(today, LocalDate.of(2026, 1, 1)))
        assertNull(remainingText(today, today))
    }

    /** Регрессия: отсечка периода — epoch day (как price_history.date), а не yyyyMMdd. */
    @Test
    fun period_cut_uses_epoch_day_not_yyyymmdd() {
        val cut = periodStartEpochDay(1, today)
        assertEquals(LocalDate.of(2026, 11, 6).toEpochDay().toInt(), cut)
        assertTrue("cut must be an epoch day, below today's epoch day", cut < today.toEpochDay())
        assertTrue("yyyyMMdd (20261206) is far above any epoch day", 20261206 > today.toEpochDay().toInt())
    }

    @Test
    fun period_all_has_no_cut() {
        assertEquals(Int.MIN_VALUE, periodStartEpochDay(0, today))
    }

    /** Регрессия: monthsUntil принимает epoch day; раньше получал yyyyMMdd и давал ~949 месяцев. */
    @Test
    fun goal_months_until_uses_epoch_days() {
        val months = GoalProjection.monthsUntil(
            today.toEpochDay().toInt(),
            LocalDate.of(2028, 4, 6).toEpochDay().toInt(),
        )
        assertEquals(16, months)
    }
}
