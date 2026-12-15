package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class BalancesTest {

    @Test
    fun splitsEquallyByDefault() {
        val weights = mapOf(1L to 1.0, 2L to 1.0, 3L to 1.0)
        val bills = listOf(BillShare(payerId = 1, amount = 30.0, owerIds = listOf(1, 2, 3)))
        assertEquals(mapOf(1L to 2000L, 2L to -1000L, 3L to -1000L), Balances.compute(weights, bills))
    }

    @Test
    fun respectsMemberWeights() {
        val weights = mapOf(1L to 1.0, 2L to 2.0)
        val bills = listOf(BillShare(payerId = 1, amount = 30.0, owerIds = listOf(1, 2)))
        assertEquals(mapOf(1L to 2000L, 2L to -2000L), Balances.compute(weights, bills))
    }

    @Test
    fun roundingAlwaysSettlesExactly() {
        val weights = mapOf(1L to 1.0, 2L to 1.0, 3L to 1.0)
        val bills = listOf(BillShare(payerId = 1, amount = 10.0, owerIds = listOf(1, 2, 3)))
        val balances = Balances.compute(weights, bills)
        assertEquals(0L, balances.values.sum())
        assertEquals(-333L, balances[2])
    }

    @Test
    fun ignoresBillsWithoutOwersOrUnknownMembers() {
        val weights = mapOf(1L to 1.0, 2L to 1.0)
        val bills = listOf(
            BillShare(payerId = 1, amount = 10.0, owerIds = emptyList()),
            BillShare(payerId = 99, amount = 10.0, owerIds = listOf(1, 2)),
        )
        assertEquals(mapOf(1L to 0L, 2L to 0L), Balances.compute(weights, bills))
    }

    @Test
    fun payerWhoIsNoOwerGetsAllBack() {
        val weights = mapOf(1L to 1.0, 2L to 1.0)
        val bills = listOf(BillShare(payerId = 1, amount = 20.0, owerIds = listOf(2)))
        assertEquals(mapOf(1L to 2000L, 2L to -2000L), Balances.compute(weights, bills))
    }

    @Test
    fun owersThatAreNoMembersAreLeftOut() {
        val weights = mapOf(1L to 1.0, 2L to 1.0)
        val bills = listOf(BillShare(payerId = 1, amount = 30.0, owerIds = listOf(1, 2, 99)))
        assertEquals(mapOf(1L to 1500L, 2L to -1500L), Balances.compute(weights, bills))
    }

    @Test
    fun membersWithoutWeightOweNothing() {
        val weights = mapOf(1L to 1.0, 2L to 0.0)
        val bills = listOf(
            BillShare(payerId = 2, amount = 10.0, owerIds = listOf(1, 2)),
            // Only weightless owers: skipped like a bill without owers.
            BillShare(payerId = 1, amount = 50.0, owerIds = listOf(2)),
        )
        assertEquals(mapOf(1L to -1000L, 2L to 1000L), Balances.compute(weights, bills))
    }

    @Test
    fun manyOddBillsStillAddUpToZero() {
        val weights = mapOf(1L to 1.0, 2L to 1.5, 3L to 2.0, 4L to 0.5)
        val bills = (1..50).map { BillShare(payerId = (it % 4 + 1).toLong(), amount = it * 3.17, owerIds = listOf(1, 2, 3, 4).take(it % 4 + 1).map(Int::toLong)) }
        val balances = Balances.compute(weights, bills)
        assertEquals(0L, balances.values.sum())
        assertEquals(weights.keys, balances.keys)
    }

    @Test
    fun noBillsMeansEveryoneIsSettled() {
        assertEquals(mapOf(1L to 0L, 2L to 0L), Balances.compute(mapOf(1L to 1.0, 2L to 1.0), emptyList()))
        assertEquals(emptyMap(), Balances.compute(emptyMap(), listOf(BillShare(1, 10.0, listOf(1)))))
    }
}
