package de.flkaiser.cloudsplit.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BillFilterTest {

    private fun bill(
        id: Long,
        what: String,
        payerId: Long = 1,
        payerName: String = "Lisa",
        categoryId: Long? = null,
        categoryName: String? = null,
        timestamp: Long = 1_000,
        comment: String = "",
        paymentModeId: Long? = null,
        paymentModeName: String? = null,
        repeats: Boolean = false,
    ) = BillItem(
        id = id, what = what, amount = 10.0, timestamp = timestamp, categoryIcon = null,
        payerName = payerName, payerColor = null, payerUserId = null, owerCount = 2, pending = false,
        payerId = payerId, categoryId = categoryId, categoryName = categoryName, comment = comment,
        paymentModeId = paymentModeId, paymentModeName = paymentModeName, repeats = repeats,
    )

    private val bills = listOf(
        bill(1, "Groceries Carrefour", payerId = 1, payerName = "Lisa", categoryId = 1, categoryName = "Food", timestamp = 100),
        bill(2, "Ski passes", payerId = 2, payerName = "Tom", categoryId = 4, categoryName = "Leisure", timestamp = 200,
            paymentModeId = 7, paymentModeName = "Card"),
        bill(3, "Train", payerId = 2, payerName = "Tom", timestamp = 300, comment = "Paris to Chamonix",
            repeats = true),
        bill(4, "Paid back", payerId = 3, payerName = "Mia", categoryId = REIMBURSEMENT_CATEGORY_ID, timestamp = 400),
    )

    private fun ids(filter: BillFilter) = filter.apply(bills).map { it.id }

    @Test
    fun emptyFilterKeepsAll() {
        assertTrue(BillFilter().isEmpty)
        assertTrue(BillFilter(query = "  ").isEmpty)
        assertEquals(listOf(1L, 2, 3, 4), ids(BillFilter()))
    }

    @Test
    fun queryMatchesWhatCommentPayerAndCategoryIgnoringCase() {
        assertEquals(listOf(1L), ids(BillFilter(query = "carrefour")))
        assertEquals(listOf(3L), ids(BillFilter(query = "CHAMONIX")))
        assertEquals(listOf(2L, 3), ids(BillFilter(query = "tom")))
        assertEquals(listOf(2L), ids(BillFilter(query = "leis")))
    }

    @Test
    fun allWordsMustMatch() {
        assertEquals(listOf(3L), ids(BillFilter(query = "tom paris")))
        assertEquals(emptyList(), ids(BillFilter(query = "lisa ski")))
    }

    @Test
    fun filtersByPaymentModeAndRepetition() {
        assertEquals(listOf(2L), ids(BillFilter(paymentModeIds = setOf(7))))
        assertEquals(listOf(1L, 3, 4), ids(BillFilter(paymentModeIds = setOf(BillFilter.NO_PAYMENT_MODE))))
        assertEquals(listOf(2L), ids(BillFilter(query = "card")))
        assertEquals(listOf(3L), ids(BillFilter(repeatingOnly = true)))
        assertTrue(!BillFilter(repeatingOnly = true).isEmpty)
    }

    @Test
    fun filtersByPayers() {
        assertEquals(listOf(2L, 3), ids(BillFilter(payerIds = setOf(2))))
        assertEquals(listOf(1L, 4), ids(BillFilter(payerIds = setOf(1, 3))))
    }

    @Test
    fun filtersByCategoriesWithNoneAndReimbursement() {
        assertEquals(listOf(1L), ids(BillFilter(categoryIds = setOf(1))))
        assertEquals(listOf(3L), ids(BillFilter(categoryIds = setOf(BillFilter.NO_CATEGORY))))
        assertEquals(listOf(3L, 4), ids(BillFilter(categoryIds = setOf(BillFilter.NO_CATEGORY, REIMBURSEMENT_CATEGORY_ID))))
    }

    @Test
    fun filtersByDateRange() {
        assertEquals(listOf(2L, 3), ids(BillFilter(from = 200, until = 400)))
        assertEquals(listOf(3L, 4), ids(BillFilter(from = 300)))
        assertEquals(listOf(1L), ids(BillFilter(until = 200)))
    }

    @Test
    fun combinesFilters() {
        assertEquals(listOf(3L), ids(BillFilter(query = "train", payerIds = setOf(2), from = 250)))
        assertEquals(emptyList(), ids(BillFilter(query = "train", payerIds = setOf(1))))
    }
}
