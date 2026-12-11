package de.flkaiser.cloudsplit.domain

/** How often Cospend repeats a bill; [code] is the API's value. */
enum class RepeatFrequency(val code: String) {
    NEVER("n"),
    DAILY("d"),
    WEEKLY("w"),
    /** Every two weeks; Cospend ignores the interval. */
    BIWEEKLY("b"),
    /** On the 1st and the 15th of each month; Cospend ignores the interval. */
    SEMI_MONTHLY("s"),
    MONTHLY("m"),
    YEARLY("y"),
    ;

    /** Whether "every N" applies. */
    val hasInterval: Boolean get() = this == DAILY || this == WEEKLY || this == MONTHLY || this == YEARLY

    companion object {
        fun fromCode(code: String?): RepeatFrequency = entries.firstOrNull { it.code == code } ?: NEVER
    }
}

/** A calendar date without time zone. */
data class CivilDate(val year: Int, val month: Int, val day: Int) : Comparable<CivilDate> {

    override fun compareTo(other: CivilDate): Int = compareValuesBy(this, other, { it.year }, { it.month }, { it.day })

    /** `YYYY-MM-DD`, the format of Cospend's `repeatuntil`. */
    fun iso(): String = "${year.toString().padStart(4, '0')}-${pad(month)}-${pad(day)}"

    fun plusDays(days: Long): CivilDate = fromEpochDay(toEpochDay() + days)

    /** Days since 1970-01-01. */
    fun toEpochDay(): Long {
        // Howard Hinnant's days_from_civil.
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = y.floorDiv(400L)
        val yoe = y - era * 400
        val mp = (month + 9) % 12
        val doy = (153 * mp + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    companion object {
        fun parse(text: String?): CivilDate? {
            val parts = text?.trim()?.split('-') ?: return null
            if (parts.size != 3) return null
            val (y, m, d) = parts.map { it.toIntOrNull() ?: return null }
            if (m !in 1..12 || d !in 1..daysInMonth(y, m)) return null
            return CivilDate(y, m, d)
        }

        fun fromEpochDay(epochDay: Long): CivilDate {
            val z = epochDay + 719468
            val era = z.floorDiv(146097L)
            val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val day = (doy - (153 * mp + 2) / 5 + 1).toInt()
            val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
            val year = (yoe + era * 400 + if (month <= 2) 1 else 0).toInt()
            return CivilDate(year, month, day)
        }

        fun daysInMonth(year: Int, month: Int): Int = when (month) {
            2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }

        private fun pad(value: Int) = value.toString().padStart(2, '0')
    }
}

/** A bill's repetition as Cospend stores it. The server creates the copies, at most once a day. */
data class BillRepeat(
    val frequency: RepeatFrequency = RepeatFrequency.NEVER,
    /** Every [interval] days, weeks, months or years; only for frequencies with [RepeatFrequency.hasInterval]. */
    val interval: Int = 1,
    /** Last day a copy may fall on, inclusive; null repeats forever. */
    val until: CivilDate? = null,
    /** Copies are for everyone active then instead of the bill's owers. */
    val includeNewMembers: Boolean = false,
) {
    val repeats: Boolean get() = frequency != RepeatFrequency.NEVER

    /**
     * The date of the copy following a bill dated [date], like Cospend's `getNextRepetitionDate`;
     * null if the bill doesn't repeat or the copy would be after [until].
     */
    fun nextAfter(date: CivilDate): CivilDate? {
        val n = interval.coerceAtLeast(1)
        val next = when (frequency) {
            RepeatFrequency.NEVER -> return null
            RepeatFrequency.DAILY -> date.plusDays(n.toLong())
            RepeatFrequency.WEEKLY -> date.plusDays(7L * n)
            RepeatFrequency.BIWEEKLY -> date.plusDays(14)
            RepeatFrequency.SEMI_MONTHLY -> when {
                date.day < 15 -> date.copy(day = 15)
                date.month == 12 -> CivilDate(date.year + 1, 1, 1)
                else -> CivilDate(date.year, date.month + 1, 1)
            }
            RepeatFrequency.MONTHLY -> {
                val months = date.month - 1 + n
                val year = date.year + months / 12
                val month = months % 12 + 1
                CivilDate(year, month, minOf(date.day, CivilDate.daysInMonth(year, month)))
            }
            RepeatFrequency.YEARLY -> {
                val year = date.year + n
                CivilDate(year, date.month, minOf(date.day, CivilDate.daysInMonth(year, date.month)))
            }
        }
        return next.takeIf { until == null || it <= until }
    }

    companion object {
        val NONE = BillRepeat()
    }
}
