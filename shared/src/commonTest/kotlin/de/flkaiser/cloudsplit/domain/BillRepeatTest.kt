package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BillRepeatTest {

    private fun next(frequency: RepeatFrequency, date: CivilDate, interval: Int = 1, until: CivilDate? = null) =
        BillRepeat(frequency, interval, until).nextAfter(date)

    @Test
    fun neverHasNoNextDate() {
        assertNull(next(RepeatFrequency.NEVER, CivilDate(2026, 1, 1)))
    }

    @Test
    fun dailyAndWeeklyCountDays() {
        assertEquals(CivilDate(2027, 1, 1), next(RepeatFrequency.DAILY, CivilDate(2026, 12, 31)))
        assertEquals(CivilDate(2026, 3, 2), next(RepeatFrequency.DAILY, CivilDate(2026, 2, 27), interval = 3))
        assertEquals(CivilDate(2024, 3, 7), next(RepeatFrequency.WEEKLY, CivilDate(2024, 2, 29)))
        assertEquals(CivilDate(2026, 1, 12), next(RepeatFrequency.WEEKLY, CivilDate(2025, 12, 22), interval = 3))
    }

    @Test
    fun biweeklyIgnoresInterval() {
        assertEquals(CivilDate(2026, 1, 15), next(RepeatFrequency.BIWEEKLY, CivilDate(2026, 1, 1), interval = 5))
    }

    @Test
    fun semiMonthlyAlternatesFirstAndFifteenth() {
        assertEquals(CivilDate(2026, 1, 15), next(RepeatFrequency.SEMI_MONTHLY, CivilDate(2026, 1, 3)))
        assertEquals(CivilDate(2026, 2, 1), next(RepeatFrequency.SEMI_MONTHLY, CivilDate(2026, 1, 15)))
        assertEquals(CivilDate(2027, 1, 1), next(RepeatFrequency.SEMI_MONTHLY, CivilDate(2026, 12, 20)))
    }

    @Test
    fun monthlyKeepsTheDayOrUsesTheMonthEnd() {
        assertEquals(CivilDate(2026, 2, 28), next(RepeatFrequency.MONTHLY, CivilDate(2026, 1, 31)))
        assertEquals(CivilDate(2024, 2, 29), next(RepeatFrequency.MONTHLY, CivilDate(2024, 1, 31)))
        assertEquals(CivilDate(2027, 2, 10), next(RepeatFrequency.MONTHLY, CivilDate(2026, 11, 10), interval = 3))
        assertEquals(CivilDate(2028, 1, 5), next(RepeatFrequency.MONTHLY, CivilDate(2026, 1, 5), interval = 24))
    }

    @Test
    fun yearlyHandlesLeapDays() {
        assertEquals(CivilDate(2025, 2, 28), next(RepeatFrequency.YEARLY, CivilDate(2024, 2, 29)))
        assertEquals(CivilDate(2028, 2, 29), next(RepeatFrequency.YEARLY, CivilDate(2024, 2, 29), interval = 4))
    }

    @Test
    fun stopsAfterUntil() {
        val until = CivilDate(2026, 3, 1)
        assertEquals(until, next(RepeatFrequency.MONTHLY, CivilDate(2026, 2, 1), until = until))
        assertNull(next(RepeatFrequency.MONTHLY, CivilDate(2026, 3, 1), until = until))
    }

    @Test
    fun parsesAndFormatsIsoDates() {
        assertEquals(CivilDate(2027, 6, 30), CivilDate.parse("2027-06-30"))
        assertEquals("2027-06-03", CivilDate(2027, 6, 3).iso())
        assertNull(CivilDate.parse(""))
        assertNull(CivilDate.parse("2027-02-30"))
        assertNull(CivilDate.parse(null))
    }

    @Test
    fun epochDaysRoundTrip() {
        assertEquals(0L, CivilDate(1970, 1, 1).toEpochDay())
        assertEquals(20819L, CivilDate(2027, 1, 1).toEpochDay())
        for (day in listOf(-1000L, 0L, 11016L, 19782L, 60000L)) {
            assertEquals(day, CivilDate.fromEpochDay(day).toEpochDay())
        }
        assertEquals(CivilDate(2000, 2, 29), CivilDate.fromEpochDay(11016))
    }

    @Test
    fun frequencyCodes() {
        assertEquals(RepeatFrequency.SEMI_MONTHLY, RepeatFrequency.fromCode("s"))
        assertEquals(RepeatFrequency.NEVER, RepeatFrequency.fromCode(null))
        assertEquals(RepeatFrequency.NEVER, RepeatFrequency.fromCode("x"))
    }
}
