package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.random.Random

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

    @Test
    fun tiesAreBrokenByMemberId() {
        val expected = listOf(Transfer(3, 1, 1000), Transfer(3, 2, 1000))
        assertEquals(expected, Settlement.optimal(mapOf(1L to 1000L, 2L to 1000L, 3L to -2000L)))
        assertEquals(expected, Settlement.optimal(mapOf(3L to -2000L, 2L to 1000L, 1L to 1000L)))
    }

    @Test
    fun centeredSettlementSkipsSettledMembers() {
        val balances = mapOf(1L to 0L, 2L to 1500L, 3L to -500L, 4L to -1000L)
        val transfers = Settlement.centeredOn(4, balances)
        assertEquals(listOf(Transfer(4, 2, 1500), Transfer(3, 4, 500)), transfers)
        assertSettles(balances, transfers)
        assertTrue(Settlement.centeredOn(1, mapOf(1L to 0L, 2L to 0L)).isEmpty())
    }

    @Test
    fun randomProjectsAlwaysSettleWithFewTransfers() {
        val random = Random(42)
        repeat(200) {
            val memberCount = random.nextInt(2, 9)
            val weights = (1L..memberCount).associateWith { listOf(0.5, 1.0, 1.0, 2.0, 3.0).random(random) }
            val bills = List(random.nextInt(1, 15)) {
                val owers = weights.keys.filter { random.nextBoolean() }.ifEmpty { listOf(weights.keys.first()) }
                BillShare(weights.keys.random(random), random.nextInt(1, 100_000) / 100.0, owers)
            }
            val balances = Balances.compute(weights, bills)
            val transfers = Settlement.optimal(balances)

            assertSettles(balances, transfers)
            assertTrue(transfers.all { it.amountCents > 0 }, "$transfers")
            // Nobody pays and receives, and each transfer settles at least one member.
            assertTrue(transfers.map { it.fromMemberId }.toSet().none { it in transfers.map { t -> t.toMemberId } }, "$transfers")
            assertTrue(transfers.size <= maxOf(0, balances.values.count { it != 0L } - 1), "$balances -> $transfers")
        }
    }
}
