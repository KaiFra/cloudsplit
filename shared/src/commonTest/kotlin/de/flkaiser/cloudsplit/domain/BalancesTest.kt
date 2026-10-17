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
}
