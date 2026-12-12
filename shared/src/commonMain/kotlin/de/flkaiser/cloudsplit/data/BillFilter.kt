package de.flkaiser.cloudsplit.data

/** Narrows the bill list of a project, on the device. Empty sets and null bounds don't filter. */
data class BillFilter(
    /** Words that must all appear in what, comment, payer, category or payment mode, ignoring case. */
    val query: String = "",
    val payerIds: Set<Long> = emptySet(),
    /** Category ids; [NO_CATEGORY] stands for bills without category. */
    val categoryIds: Set<Long> = emptySet(),
    /** Payment mode ids; [NO_PAYMENT_MODE] stands for bills without payment mode. */
    val paymentModeIds: Set<Long> = emptySet(),
    /** Only bills the server repeats. */
    val repeatingOnly: Boolean = false,
    /** Unix seconds, inclusive. */
    val from: Long? = null,
    /** Unix seconds, exclusive. */
    val until: Long? = null,
) {
    val isEmpty: Boolean
        get() = query.isBlank() && payerIds.isEmpty() && categoryIds.isEmpty() && paymentModeIds.isEmpty() &&
            !repeatingOnly && from == null && until == null

    fun matches(bill: BillItem): Boolean {
        if (payerIds.isNotEmpty() && bill.payerId !in payerIds) return false
        if (categoryIds.isNotEmpty() && (bill.categoryId ?: NO_CATEGORY) !in categoryIds) return false
        if (paymentModeIds.isNotEmpty() && (bill.paymentModeId ?: NO_PAYMENT_MODE) !in paymentModeIds) return false
        if (repeatingOnly && !bill.repeats) return false
        if (from != null && bill.timestamp < from) return false
        if (until != null && bill.timestamp >= until) return false
        val fields = listOfNotNull(bill.what, bill.comment, bill.payerName, bill.categoryName, bill.paymentModeName)
        return words().all { word -> fields.any { it.contains(word, ignoreCase = true) } }
    }

    fun apply(bills: List<BillItem>): List<BillItem> = if (isEmpty) bills else bills.filter(::matches)

    private fun words(): List<String> = query.split(WHITESPACE).filter { it.isNotEmpty() }

    companion object {
        /** Stands for bills without category in [categoryIds]; Cospend never uses 0 as category id. */
        const val NO_CATEGORY = 0L
        /** Stands for bills without payment mode in [paymentModeIds]; Cospend never uses 0 as id. */
        const val NO_PAYMENT_MODE = 0L
        private val WHITESPACE = Regex("\\s+")
    }
}
