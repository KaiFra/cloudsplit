package de.flkaiser.moneybuster.domain

import kotlin.math.abs
import kotlin.math.min

/** A payment of [amountCents] from member [fromMemberId] to member [toMemberId]. */
data class Transfer(val fromMemberId: Long, val toMemberId: Long, val amountCents: Long)

/**
 * Turns member balances (in cents; positive = is owed money, negative = owes money)
 * into a list of transfers that settles the project.
 */
object Settlement {

    /**
     * Greedy settlement with few transfers: repeatedly lets the biggest debtor pay
     * the biggest creditor. Same strategy as Cospend and the legacy app.
     */
    fun optimal(balances: Map<Long, Long>): List<Transfer> {
        // Ties are broken by member id so results are deterministic.
        val byAmountDesc = compareByDescending<Pair<Long, Long>> { it.second }.thenBy { it.first }
        val creditors = balances.filterValues { it > 0 }.toList().sortedWith(byAmountDesc).toMutableList()
        val debtors = balances.filterValues { it < 0 }.map { it.key to -it.value }
            .sortedWith(byAmountDesc).toMutableList()

        val transfers = mutableListOf<Transfer>()
        while (creditors.isNotEmpty() && debtors.isNotEmpty()) {
            val (creditor, credit) = creditors.removeAt(0)
            val (debtor, debt) = debtors.removeAt(0)
            val amount = min(credit, debt)
            transfers += Transfer(debtor, creditor, amount)
            if (credit > amount) creditors.insertSorted(creditor to credit - amount, byAmountDesc)
            if (debt > amount) debtors.insertSorted(debtor to debt - amount, byAmountDesc)
        }
        return transfers
    }

    /** Settles every member directly with [centerMemberId]. */
    fun centeredOn(centerMemberId: Long, balances: Map<Long, Long>): List<Transfer> =
        balances.filterKeys { it != centerMemberId }
            .filterValues { it != 0L }
            .toList()
            .sortedBy { it.first }
            .map { (memberId, balance) ->
                if (balance > 0) Transfer(centerMemberId, memberId, balance)
                else Transfer(memberId, centerMemberId, abs(balance))
            }

    private fun <T> MutableList<T>.insertSorted(item: T, comparator: Comparator<T>) {
        val index = binarySearch(item, comparator).let { if (it < 0) -it - 1 else it }
        add(index, item)
    }
}
