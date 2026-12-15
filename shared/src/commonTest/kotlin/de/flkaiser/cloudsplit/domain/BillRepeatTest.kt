package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun semiMonthlyInDecemberAndOnTheFifteenth() {
        assertEquals(CivilDate(2026, 12, 15), next(RepeatFrequency.SEMI_MONTHLY, CivilDate(2026, 12, 3)))
        assertEquals(CivilDate(2027, 1, 1), next(RepeatFrequency.SEMI_MONTHLY, CivilDate(2026, 12, 15)))
        assertEquals(CivilDate(2026, 3, 1), next(RepeatFrequency.SEMI_MONTHLY, CivilDate(2026, 2, 28)))
    }

    @Test
    fun monthlyCrossesYears() {
        assertEquals(CivilDate(2027, 1, 15), next(RepeatFrequency.MONTHLY, CivilDate(2026, 12, 15)))
        assertEquals(CivilDate(2027, 3, 31), next(RepeatFrequency.MONTHLY, CivilDate(2026, 3, 31), interval = 12))
        assertEquals(CivilDate(2027, 4, 30), next(RepeatFrequency.MONTHLY, CivilDate(2026, 12, 31), interval = 4))
    }

    @Test
    fun intervalBelowOneCountsAsOne() {
        assertEquals(CivilDate(2026, 1, 2), next(RepeatFrequency.DAILY, CivilDate(2026, 1, 1), interval = 0))
        assertEquals(CivilDate(2026, 2, 1), next(RepeatFrequency.MONTHLY, CivilDate(2026, 1, 1), interval = -3))
    }

    @Test
    fun yearlyIntoACenturyWithoutLeapDay() {
        assertEquals(CivilDate(2100, 2, 28), next(RepeatFrequency.YEARLY, CivilDate(2096, 2, 29), interval = 4))
    }

    @Test
    fun untilIsInclusiveForEveryFrequency() {
        val start = CivilDate(2026, 1, 1)
        for (frequency in RepeatFrequency.entries.filter { it != RepeatFrequency.NEVER }) {
            val next = BillRepeat(frequency).nextAfter(start)!!
            assertEquals(next, BillRepeat(frequency, until = next).nextAfter(start), "$frequency")
            assertNull(BillRepeat(frequency, until = next.plusDays(-1)).nextAfter(start), "$frequency")
        }
    }

    @Test
    fun leapYearRules() {
        assertEquals(28, CivilDate.daysInMonth(1900, 2))
        assertEquals(29, CivilDate.daysInMonth(2000, 2))
        assertEquals(29, CivilDate.daysInMonth(2028, 2))
        assertEquals(28, CivilDate.daysInMonth(2027, 2))
        assertEquals(30, CivilDate.daysInMonth(2027, 11))
        assertEquals(31, CivilDate.daysInMonth(2027, 12))
    }

    @Test
    fun rejectsMalformedDates() {
        assertEquals(CivilDate(2027, 6, 30), CivilDate.parse(" 2027-06-30 "))
        assertNull(CivilDate.parse("2027-13-01"))
        assertNull(CivilDate.parse("2027-00-10"))
        assertNull(CivilDate.parse("2027-06-31"))
        assertNull(CivilDate.parse("2027-1"))
        assertNull(CivilDate.parse("2027-06-30-1"))
        assertNull(CivilDate.parse("abc-de-fg"))
        assertNull(CivilDate.parse("2027/06/30"))
    }

    @Test
    fun formatsShortYearsAndCompares() {
        assertEquals("0987-01-02", CivilDate(987, 1, 2).iso())
        assertTrue(CivilDate(2026, 12, 31) < CivilDate(2027, 1, 1))
        assertTrue(CivilDate(2027, 2, 1) > CivilDate(2027, 1, 31))
        assertEquals(CivilDate(2026, 12, 31), CivilDate(2027, 1, 1).plusDays(-1))
    }

    @Test
    fun everyDayOfTwoLeapCyclesRoundTrips() {
        var date = CivilDate(1999, 1, 1)
        val firstDay = date.toEpochDay()
        for (offset in 0L until 8 * 366) {
            assertEquals(firstDay + offset, date.toEpochDay())
            assertEquals(date, CivilDate.parse(date.iso()))
            date = date.plusDays(1)
        }
    }

    @Test
    fun everyFrequencyRoundTripsItsCode() {
        for (frequency in RepeatFrequency.entries) assertEquals(frequency, RepeatFrequency.fromCode(frequency.code))
        assertEquals(
            setOf(RepeatFrequency.DAILY, RepeatFrequency.WEEKLY, RepeatFrequency.MONTHLY, RepeatFrequency.YEARLY),
            RepeatFrequency.entries.filter { it.hasInterval }.toSet(),
        )
        assertFalse(BillRepeat.NONE.repeats)
        assertTrue(BillRepeat(RepeatFrequency.DAILY).repeats)
    }
}
