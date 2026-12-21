package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class StatisticsTest {

    /** Month key from a timestamp, in UTC: good enough for tests with mid-month timestamps. */
    private val monthOf: (Long) -> Int = { seconds ->
        val days = seconds / 86_400
        // Civil-from-days (Howard Hinnant)
        val z = days + 719_468
        val era = z / 146_097
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val month = if (mp < 10) mp + 3 else mp - 9
        val year = yoe + era * 400 + if (month <= 2) 1 else 0
        (year * 100 + month).toInt()
    }

    private val nov = 1_763_208_000L // 2025-11-15
    private val dec = 1_765_800_000L // 2025-12-15

    @Test
    fun computesMembersCategoriesAndMonths() {
        val stats = StatisticsCalculator.compute(
            mapOf(1L to 1.0, 2L to 1.0, 3L to 2.0),
            listOf(
                StatsBill(payerId = 1, amount = 30.0, owerIds = listOf(1, 2), categoryId = 5, timestamp = nov),
                StatsBill(payerId = 2, amount = 60.0, owerIds = listOf(1, 2, 3), categoryId = 0, timestamp = dec),
                StatsBill(payerId = 3, amount = 10.0, owerIds = listOf(3), categoryId = 5, timestamp = dec),
            ),
            monthOf,
        )

        assertEquals(10000, stats.totalCents)
        assertEquals(3, stats.billCount)
        assertEquals(
            listOf(MemberStat(3, 1000, 4000), MemberStat(2, 6000, 3000), MemberStat(1, 3000, 3000)),
            stats.members,
        )
        assertEquals(listOf(CategoryStat(null, 6000), CategoryStat(5, 4000)), stats.categories)
        assertEquals(listOf(MonthStat(202512, 7000), MonthStat(202511, 3000)), stats.months)
    }

    @Test
    fun sharesAddUpToTotal() {
        val stats = StatisticsCalculator.compute(
            mapOf(1L to 1.0, 2L to 1.0, 3L to 1.0),
            listOf(StatsBill(1, 10.0, listOf(1, 2, 3), null, nov)),
            monthOf,
        )
        assertEquals(1000, stats.members.sumOf { it.spentCents })
        assertEquals(1000, stats.members.sumOf { it.paidCents })
    }

    @Test
    fun spendingPerDay() {
        val bills = listOf(
            StatsBill(1, 10.0, listOf(1), null, dec),
            StatsBill(1, 5.0, listOf(1), null, nov),
            StatsBill(1, 2.5, listOf(1), null, dec + 60),
            StatsBill(9, 99.0, listOf(1), null, nov), // unknown payer
        )
        val days = StatisticsCalculator.perDay(mapOf(1L to 1.0), bills) { CivilDate.fromEpochDay(it / 86_400) }
        assertEquals(listOf(DayStat(CivilDate(2025, 11, 15), 500), DayStat(CivilDate(2025, 12, 15), 1250)), days)
    }

    @Test
    fun skipsBillsOfUnknownMembers() {
        val stats = StatisticsCalculator.compute(
            mapOf(1L to 1.0),
            listOf(StatsBill(9, 10.0, listOf(1), null, nov), StatsBill(1, 5.0, listOf(9), null, nov)),
            monthOf,
        )
        assertEquals(0, stats.billCount)
        assertEquals(0, stats.totalCents)
        assertEquals(emptyList(), stats.months)
    }

    @Test
    fun noBillsGiveEmptyStatistics() {
        val stats = StatisticsCalculator.compute(mapOf(1L to 1.0, 2L to 1.0), emptyList(), monthOf)
        assertEquals(0, stats.totalCents)
        assertEquals(0, stats.billCount)
        assertEquals(listOf(MemberStat(1, 0, 0), MemberStat(2, 0, 0)).toSet(), stats.members.toSet())
        assertEquals(emptyList(), stats.categories)
        assertEquals(emptyList(), stats.months)
    }

    @Test
    fun categoryZeroAndNullAreBothWithoutCategory() {
        val stats = StatisticsCalculator.compute(
            mapOf(1L to 1.0),
            listOf(StatsBill(1, 10.0, listOf(1), null, nov), StatsBill(1, 5.0, listOf(1), 0, nov)),
            monthOf,
        )
        assertEquals(listOf(CategoryStat(null, 1500)), stats.categories)
    }

    @Test
    fun monthsComeFromTheGivenFunction() {
        val stats = StatisticsCalculator.compute(
            mapOf(1L to 1.0),
            listOf(StatsBill(1, 10.0, listOf(1), null, 1), StatsBill(1, 5.0, listOf(1), null, 2), StatsBill(1, 1.0, listOf(1), null, 3)),
            { if (it == 2L) 202602 else 202601 },
        )
        assertEquals(listOf(MonthStat(202602, 500), MonthStat(202601, 1100)), stats.months)
    }

    @Test
    fun roundedPartsAddUpToTheTotal() {
        val stats = StatisticsCalculator.compute(
            mapOf(1L to 1.0, 2L to 1.0, 3L to 1.0),
            (1..9).map { StatsBill((it % 3 + 1).toLong(), 3.33 * it, listOf(1, 2, 3), (it % 4).toLong(), nov + it * 2_700_000L) },
            monthOf,
        )
        assertEquals(stats.totalCents, stats.members.sumOf { it.spentCents })
        assertEquals(stats.totalCents, stats.members.sumOf { it.paidCents })
        assertEquals(stats.totalCents, stats.categories.sumOf { it.totalCents })
        assertEquals(stats.totalCents, stats.months.sumOf { it.totalCents })
        assertEquals(stats.months.sortedByDescending { it.month }, stats.months)
    }
}
