package de.flkaiser.moneybuster.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettlementTest {

    @Test
    fun settledProjectNeedsNoTransfers() {
        assertTrue(Settlement.optimal(mapOf(1L to 0L, 2L to 0L)).isEmpty())
    }

    @Test
    fun biggestDebtorPaysBiggestCreditorFirst() {
        // 1 paid 60 for three people, 2 paid 30 for three people.
        val balances = mapOf(1L to 3000L, 2L to 0L, 3L to -3000L)
        assertEquals(listOf(Transfer(3, 1, 3000)), Settlement.optimal(balances))

        val uneven = mapOf(1L to 5000L, 2L to -2000L, 3L to -3000L, 4L to 0L)
        assertEquals(
            listOf(Transfer(3, 1, 3000), Transfer(2, 1, 2000)),
            Settlement.optimal(uneven),
        )
    }

    @Test
    fun remainderIsCarriedOver() {
        val balances = mapOf(1L to 7000L, 2L to 1000L, 3L to -4000L, 4L to -4000L)
        val transfers = Settlement.optimal(balances)
        assertEquals(
            listOf(Transfer(3, 1, 4000), Transfer(4, 1, 3000), Transfer(4, 2, 1000)),
            transfers,
        )
        assertSettles(balances, transfers)
    }

    @Test
    fun centeredSettlementGoesThroughOneMember() {
        val balances = mapOf(1L to 5000L, 2L to -2000L, 3L to -3000L)
        val transfers = Settlement.centeredOn(3, balances)
        assertEquals(listOf(Transfer(3, 1, 5000), Transfer(2, 3, 2000)), transfers)
        assertSettles(balances, transfers)
    }

    private fun assertSettles(balances: Map<Long, Long>, transfers: List<Transfer>) {
        val result = balances.toMutableMap()
        for (t in transfers) {
            result[t.fromMemberId] = result.getValue(t.fromMemberId) + t.amountCents
            result[t.toMemberId] = result.getValue(t.toMemberId) - t.amountCents
        }
        assertTrue(result.values.all { it == 0L }, "unsettled: $result")
    }
}
