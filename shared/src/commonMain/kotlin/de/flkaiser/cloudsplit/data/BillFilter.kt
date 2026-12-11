package de.flkaiser.cloudsplit.data

/** Narrows the bill list of a project, on the device. Empty sets and null bounds don't filter. */
data class BillFilter(
    /** Words that must all appear in what, comment, payer or category, ignoring case. */
    val query: String = "",
    val payerIds: Set<Long> = emptySet(),
    /** Category ids; [NO_CATEGORY] stands for bills without category. */
    val categoryIds: Set<Long> = emptySet(),
    /** Unix seconds, inclusive. */
    val from: Long? = null,
    /** Unix seconds, exclusive. */
    val until: Long? = null,
) {
    val isEmpty: Boolean
        get() = query.isBlank() && payerIds.isEmpty() && categoryIds.isEmpty() && from == null && until == null

    fun matches(bill: BillItem): Boolean {
        if (payerIds.isNotEmpty() && bill.payerId !in payerIds) return false
        if (categoryIds.isNotEmpty() && (bill.categoryId ?: NO_CATEGORY) !in categoryIds) return false
        if (from != null && bill.timestamp < from) return false
        if (until != null && bill.timestamp >= until) return false
        val fields = listOfNotNull(bill.what, bill.comment, bill.payerName, bill.categoryName)
        return words().all { word -> fields.any { it.contains(word, ignoreCase = true) } }
    }

    fun apply(bills: List<BillItem>): List<BillItem> = if (isEmpty) bills else bills.filter(::matches)

    private fun words(): List<String> = query.split(WHITESPACE).filter { it.isNotEmpty() }

    companion object {
        /** Stands for bills without category in [categoryIds]; Cospend never uses 0 as category id. */
        const val NO_CATEGORY = 0L
        private val WHITESPACE = Regex("\\s+")
    }
}
