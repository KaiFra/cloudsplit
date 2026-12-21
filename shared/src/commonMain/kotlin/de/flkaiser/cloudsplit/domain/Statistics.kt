package de.flkaiser.cloudsplit.domain

import kotlin.math.abs
import kotlin.math.roundToLong

/** A spending bill for statistics: [payerId] paid [amount] for [owerIds]; [timestamp] in Unix seconds. */
data class StatsBill(
    val payerId: Long,
    val amount: Double,
    val owerIds: Collection<Long>,
    /** Cospend category id; null or 0 for none. */
    val categoryId: Long?,
    val timestamp: Long,
)

/** What a member paid and what their share of the bills was, in cents. */
data class MemberStat(val memberId: Long, val paidCents: Long, val spentCents: Long)

/** Spending per category in cents; [categoryId] null for bills without category. */
data class CategoryStat(val categoryId: Long?, val totalCents: Long)

/** Spending per month in cents; [month] is `year * 100 + month`, e.g. 202612. */
data class MonthStat(val month: Int, val totalCents: Long)

/** Spending on one day in cents. */
data class DayStat(val date: CivilDate, val totalCents: Long)

data class Statistics(
    val totalCents: Long,
    val billCount: Int,
    /** By share, largest first. */
    val members: List<MemberStat>,
    /** Largest first. */
    val categories: List<CategoryStat>,
    /** Newest first. */
    val months: List<MonthStat>,
)

object StatisticsCalculator {

    /**
     * Splits each bill among its owers by member weight, like [Balances]. Bills whose payer or owers
     * aren't [memberWeights] members are skipped. [monthOf] maps a timestamp to its month key in
     * the user's time zone.
     */
    fun compute(memberWeights: Map<Long, Double>, bills: List<StatsBill>, monthOf: (Long) -> Int): Statistics {
        val paid = memberWeights.keys.associateWith { 0.0 }.toMutableMap()
        val spent = memberWeights.keys.associateWith { 0.0 }.toMutableMap()
        val categories = mutableMapOf<Long?, Double>()
        val months = mutableMapOf<Int, Double>()
        var total = 0.0
        var count = 0

        for (bill in bills) {
            val owers = bill.owerIds.filter { it in memberWeights }
            val totalWeight = owers.sumOf { memberWeights.getValue(it) }
            if (bill.payerId !in memberWeights || totalWeight <= 0.0) continue
            count++
            total += bill.amount
            paid[bill.payerId] = paid.getValue(bill.payerId) + bill.amount
            for (ower in owers) {
                spent[ower] = spent.getValue(ower) + bill.amount * memberWeights.getValue(ower) / totalWeight
            }
            val category = bill.categoryId?.takeIf { it != 0L }
            categories[category] = (categories[category] ?: 0.0) + bill.amount
            val month = monthOf(bill.timestamp)
            months[month] = (months[month] ?: 0.0) + bill.amount
        }

        val totalCents = (total * 100).roundToLong()
        val paidCents = toCents(paid, totalCents)
        val spentCents = toCents(spent, totalCents)
        return Statistics(
            totalCents = totalCents,
            billCount = count,
            members = memberWeights.keys
                .map { MemberStat(it, paidCents.getValue(it), spentCents.getValue(it)) }
                .sortedWith(compareByDescending<MemberStat> { it.spentCents }.thenByDescending { it.paidCents }),
            categories = toCents(categories, totalCents)
                .map { CategoryStat(it.key, it.value) }
                .sortedByDescending { it.totalCents },
            months = toCents(months, totalCents)
                .map { MonthStat(it.key, it.value) }
                .sortedByDescending { it.month },
        )
    }

    /** Spending per day, oldest first, of the bills [compute] counts. [dateOf] maps a timestamp to its day. */
    fun perDay(memberWeights: Map<Long, Double>, bills: List<StatsBill>, dateOf: (Long) -> CivilDate): List<DayStat> {
        val counted = bills.filter { bill ->
            bill.payerId in memberWeights && bill.owerIds.sumOf { memberWeights[it] ?: 0.0 } > 0.0
        }
        val days = counted.groupBy { dateOf(it.timestamp) }.mapValues { (_, group) -> group.sumOf { it.amount } }
        return toCents(days, (counted.sumOf { it.amount } * 100).roundToLong())
            .map { DayStat(it.key, it.value) }
            .sortedBy { it.date }
    }

    /** Rounds to cents; the rounding remainder goes to the largest value so the parts add up to [totalCents]. */
    private fun <K> toCents(values: Map<K, Double>, totalCents: Long): Map<K, Long> {
        val cents = values.mapValues { (it.value * 100).roundToLong() }.toMutableMap()
        if (cents.isEmpty()) return cents
        val drift = cents.values.sum() - totalCents
        if (drift != 0L) {
            val largest = cents.maxBy { abs(it.value) }.key
            cents[largest] = cents.getValue(largest) - drift
        }
        return cents
    }
}
