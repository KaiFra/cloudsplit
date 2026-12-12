package de.flkaiser.cloudsplit.domain

import kotlin.math.roundToLong

/** One bill to create when a bill is split with own amounts. */
data class SplitPart(val amount: Double, val owerIds: Set<Long>)

/**
 * Splits a bill where some members have their own amount (what they ordered themselves) and the
 * rest is shared by [owerIds], like Cospend's "even split with personal parts" and "custom owed
 * amount per member" modes. Cospend bills have no per-member amounts, so this becomes one bill
 * per own amount plus one for the shared rest.
 */
object OwnAmounts {

    /** The shared bill comes first, so editing a bill keeps it as the shared one when there is one. */
    fun split(total: Double, owerIds: Set<Long>, own: Map<Long, Double>): List<SplitPart> {
        val parts = own.filterValues { it.toCents() > 0 }.map { (id, amount) -> SplitPart(amount, setOf(id)) }
        val restCents = rest(total, own).toCents()
        val shared = if (restCents > 0 && owerIds.isNotEmpty()) listOf(SplitPart(restCents / 100.0, owerIds)) else emptyList()
        return shared + parts
    }

    /** What's left for [split]'s shared bill; negative if the own amounts exceed the total. */
    fun rest(total: Double, own: Map<Long, Double>): Double =
        (total.toCents() - own.values.sumOf { it.toCents() }) / 100.0

    /**
     * What each member pays in the end: their own amount plus their part of the rest, split by
     * [weights] like Cospend does.
     */
    fun shares(total: Double, owerIds: Set<Long>, own: Map<Long, Double>, weights: Map<Long, Double>): Map<Long, Double> {
        val rest = rest(total, own).coerceAtLeast(0.0)
        val totalWeight = owerIds.sumOf { weights[it] ?: 1.0 }
        val result = own.filterValues { it.toCents() > 0 }.toMutableMap()
        if (totalWeight > 0 && rest > 0) {
            owerIds.forEach { id -> result[id] = (result[id] ?: 0.0) + rest * (weights[id] ?: 1.0) / totalWeight }
        }
        return result
    }

    private fun Double.toCents(): Long = (this * 100).roundToLong()
}
