package de.flkaiser.cloudsplit.domain

import kotlin.math.abs
import kotlin.math.roundToLong

/** What a bill means for balances: [payerId] paid [amount] for [owerIds]. */
data class BillShare(val payerId: Long, val amount: Double, val owerIds: Collection<Long>)

object Balances {

    /**
     * Balance per member in cents (positive = is owed money). Each bill is split among its owers
     * by member weight, like Cospend does.
     *
     * Rounding to cents can leave the total a few cents off zero; that remainder goes to the
     * member with the largest balance so the result always settles exactly.
     */
    fun compute(memberWeights: Map<Long, Double>, bills: List<BillShare>): Map<Long, Long> {
        val balances = memberWeights.keys.associateWith { 0.0 }.toMutableMap()
        for (bill in bills) {
            val owers = bill.owerIds.filter { it in memberWeights }
            val totalWeight = owers.sumOf { memberWeights.getValue(it) }
            if (bill.payerId !in memberWeights || totalWeight <= 0.0) continue
            balances[bill.payerId] = balances.getValue(bill.payerId) + bill.amount
            for (ower in owers) {
                balances[ower] = balances.getValue(ower) - bill.amount * memberWeights.getValue(ower) / totalWeight
            }
        }

        val cents = balances.mapValues { (it.value * 100).roundToLong() }.toMutableMap()
        val drift = cents.values.sum()
        if (drift != 0L) {
            val largest = cents.maxByOrNull { abs(it.value) }?.key
            if (largest != null) cents[largest] = cents.getValue(largest) - drift
        }
        return cents
    }
}
