package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpendingChartTest {

    private fun day(year: Int, month: Int, day: Int, cents: Long) = DayStat(CivilDate(year, month, day), cents)

    @Test
    fun shortTimesShowEveryDay() {
        val chart = SpendingChart.of(listOf(day(2026, 2, 27, 100), day(2026, 3, 2, 300)))!!
        assertEquals(ChartUnit.DAY, chart.unit)
        assertEquals(
            listOf(
                CivilDate(2026, 2, 27) to 100L, CivilDate(2026, 2, 28) to 0L,
                CivilDate(2026, 3, 1) to 0L, CivilDate(2026, 3, 2) to 300L,
            ),
            chart.buckets.map { it.start to it.totalCents },
        )
    }

    @Test
    fun aYearShowsAllItsMonths() {
        val chart = SpendingChart.of(
            listOf(day(2026, 2, 1, 100), day(2026, 2, 28, 50), day(2026, 12, 31, 7)),
            first = CivilDate(2026, 1, 1),
            last = CivilDate(2026, 12, 31),
        )!!
        assertEquals(ChartUnit.MONTH, chart.unit)
        assertEquals(12, chart.buckets.size)
        assertEquals(ChartBucket(CivilDate(2026, 2, 1), 150), chart.buckets[1])
        assertEquals(ChartBucket(CivilDate(2026, 12, 1), 7), chart.buckets.last())
    }

    @Test
    fun monthsCrossTheYear() {
        val chart = SpendingChart.of(listOf(day(2025, 11, 5, 1), day(2026, 2, 5, 2)))!!
        assertEquals(
            listOf(CivilDate(2025, 11, 1), CivilDate(2025, 12, 1), CivilDate(2026, 1, 1), CivilDate(2026, 2, 1)),
            chart.buckets.map { it.start },
        )
    }

    @Test
    fun manyYearsShowYears() {
        val chart = SpendingChart.of(listOf(day(2020, 5, 1, 100), day(2024, 6, 1, 200)))!!
        assertEquals(ChartUnit.YEAR, chart.unit)
        assertEquals(listOf(100L, 0L, 0L, 0L, 200L), chart.buckets.map { it.totalCents })
    }

    @Test
    fun daysOutsideTheLimitsDontCount() {
        val chart = SpendingChart.of(
            listOf(day(2026, 1, 31, 100), day(2026, 2, 1, 20)), CivilDate(2026, 2, 1), CivilDate(2026, 2, 28),
        )!!
        assertEquals(28, chart.buckets.size)
        assertEquals(20, chart.buckets.sumOf { it.totalCents })
    }

    @Test
    fun nothingToShow() = assertNull(SpendingChart.of(emptyList()))
}
