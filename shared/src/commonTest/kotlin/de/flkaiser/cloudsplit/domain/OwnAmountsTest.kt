package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class OwnAmountsTest {

    @Test
    fun ownAmountsOnlyMakeOneBillEach() {
        val parts = OwnAmounts.split(total = 30.5, owerIds = setOf(1, 2), own = mapOf(1L to 12.5, 2L to 18.0))
        assertEquals(listOf(SplitPart(12.5, setOf(1)), SplitPart(18.0, setOf(2))), parts)
    }

    @Test
    fun restIsSharedByTheOwers() {
        val parts = OwnAmounts.split(total = 40.0, owerIds = setOf(1, 2, 3), own = mapOf(1L to 12.5, 3L to 0.0))
        assertEquals(listOf(SplitPart(27.5, setOf(1, 2, 3)), SplitPart(12.5, setOf(1))), parts)
    }

    @Test
    fun restAvoidsFloatingPointLeftovers() {
        assertEquals(0.0, OwnAmounts.rest(0.3, mapOf(1L to 0.1, 2L to 0.2)))
        assertEquals(emptyList(), OwnAmounts.split(0.3, setOf(1), mapOf(1L to 0.1, 2L to 0.2)).filter { it.owerIds.size > 1 })
    }

    @Test
    fun negativeRestWhenOwnAmountsExceedTheTotal() {
        assertEquals(-5.0, OwnAmounts.rest(10.0, mapOf(1L to 15.0)))
    }

    @Test
    fun sharesAddOwnAmountAndWeightedRest() {
        val shares = OwnAmounts.shares(
            total = 50.0,
            owerIds = setOf(1, 2),
            own = mapOf(1L to 20.0, 3L to 6.0),
            weights = mapOf(1L to 1.0, 2L to 2.0, 3L to 1.0),
        )
        assertEquals(mapOf(1L to 28.0, 2L to 16.0, 3L to 6.0), shares)
    }
}
