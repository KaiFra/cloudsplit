package de.flkaiser.cloudsplit.domain

/** What one column of a [SpendingChart] stands for. */
enum class ChartUnit { DAY, MONTH, YEAR }

/** One column: spending in the day, month or year that begins with [start]. */
data class ChartBucket(val start: CivilDate, val totalCents: Long)

/** Spending over time, oldest first, with empty columns for times without bills. */
data class SpendingChart(val unit: ChartUnit, val buckets: List<ChartBucket>) {
    companion object {
        private const val MAX_DAYS = 62
        private const val MAX_MONTHS = 36

        /**
         * Columns from [first] to [last] (both inclusive; by default from the first to the last day
         * with spending): days for up to two months, months for up to three years, else years.
         * Null if there is nothing to show.
         */
        fun of(days: List<DayStat>, first: CivilDate? = null, last: CivilDate? = null): SpendingChart? {
            val from = first ?: days.minOfOrNull { it.date } ?: return null
            val until = last ?: days.maxOfOrNull { it.date } ?: return null
            if (until < from) return null
            val shown = days.filter { it.date in from..until }

            val months = (until.year - from.year) * 12 + until.month - from.month + 1
            val unit = when {
                until.toEpochDay() - from.toEpochDay() < MAX_DAYS -> ChartUnit.DAY
                months <= MAX_MONTHS -> ChartUnit.MONTH
                else -> ChartUnit.YEAR
            }
            val starts = when (unit) {
                ChartUnit.DAY -> (from.toEpochDay()..until.toEpochDay()).map(CivilDate::fromEpochDay)
                ChartUnit.MONTH -> (0 until months).map {
                    val month = from.month - 1 + it
                    CivilDate(from.year + month / 12, month % 12 + 1, 1)
                }
                ChartUnit.YEAR -> (from.year..until.year).map { CivilDate(it, 1, 1) }
            }
            val totals = shown.groupBy {
                when (unit) {
                    ChartUnit.DAY -> it.date
                    ChartUnit.MONTH -> it.date.copy(day = 1)
                    ChartUnit.YEAR -> CivilDate(it.date.year, 1, 1)
                }
            }
            return SpendingChart(unit, starts.map { start -> ChartBucket(start, totals[start].orEmpty().sumOf { it.totalCents }) })
        }
    }
}
