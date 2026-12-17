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

    @Test
    fun noSharedBillWithoutOwers() {
        assertEquals(listOf(SplitPart(5.0, setOf(1))), OwnAmounts.split(total = 20.0, owerIds = emptySet(), own = mapOf(1L to 5.0)))
    }

    @Test
    fun noSharedBillWhenOwnAmountsExceedTheTotal() {
        assertEquals(listOf(SplitPart(15.0, setOf(1))), OwnAmounts.split(total = 10.0, owerIds = setOf(1, 2), own = mapOf(1L to 15.0)))
    }

    @Test
    fun withoutOwnAmountsTheWholeBillIsShared() {
        assertEquals(listOf(SplitPart(42.0, setOf(1, 2))), OwnAmounts.split(total = 42.0, owerIds = setOf(1, 2), own = emptyMap()))
    }

    @Test
    fun partsAddUpToTheTotal() {
        val parts = OwnAmounts.split(total = 47.3, owerIds = setOf(1, 2, 3), own = mapOf(1L to 12.9, 2L to 8.45))
        assertEquals(SplitPart(25.95, setOf(1, 2, 3)), parts.first())
        assertEquals(47.3, parts.sumOf { it.amount }, 1e-9)
    }

    @Test
    fun sharesWithoutRestAreTheOwnAmounts() {
        val shares = OwnAmounts.shares(total = 10.0, owerIds = setOf(1, 2), own = mapOf(1L to 15.0), weights = emptyMap())
        assertEquals(mapOf(1L to 15.0), shares)
    }

    @Test
    fun sharesDefaultToWeightOne() {
        val shares = OwnAmounts.shares(total = 10.0, owerIds = setOf(1, 2), own = emptyMap(), weights = emptyMap())
        assertEquals(mapOf(1L to 5.0, 2L to 5.0), shares)
    }

    @Test
    fun sharesAddUpToTheTotal() {
        val shares = OwnAmounts.shares(
            total = 100.0,
            owerIds = setOf(1, 2, 3),
            own = mapOf(2L to 17.5, 4L to 9.99),
            weights = mapOf(1L to 1.0, 2L to 2.0, 3L to 0.5),
        )
        assertEquals(100.0, shares.values.sum(), 1e-9)
        assertEquals(setOf(1L, 2L, 3L, 4L), shares.keys)
    }
}
