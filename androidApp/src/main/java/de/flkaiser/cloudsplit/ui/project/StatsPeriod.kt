package de.flkaiser.cloudsplit.ui.project

import de.flkaiser.cloudsplit.domain.CivilDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Which bills the statistics count. */
sealed interface StatsPeriod {
    data object All : StatsPeriod
    data object ThisMonth : StatsPeriod
    data object LastMonth : StatsPeriod
    data object ThisYear : StatsPeriod

    /** [from] and [until] in Unix seconds; until is the start of the day after the last one. */
    data class Custom(val from: Long, val until: Long) : StatsPeriod

    /** First and last day, or null without limits. */
    fun days(today: LocalDate, zone: ZoneId): Pair<LocalDate, LocalDate>? = when (this) {
        All -> null
        ThisMonth -> today.withDayOfMonth(1) to today.withDayOfMonth(today.lengthOfMonth())
        LastMonth -> today.withDayOfMonth(1).let { it.minusMonths(1) to it.minusDays(1) }
        ThisYear -> LocalDate.of(today.year, 1, 1) to LocalDate.of(today.year, 12, 31)
        is Custom -> from.toLocalDate(zone) to (until - 1).toLocalDate(zone)
    }

    /** Timestamps of the bills in the period, in Unix seconds. */
    fun timestamps(today: LocalDate, zone: ZoneId): LongRange? = days(today, zone)?.let { (first, last) ->
        first.atStartOfDay(zone).toEpochSecond()..<last.plusDays(1).atStartOfDay(zone).toEpochSecond()
    }
}

internal fun Long.toLocalDate(zone: ZoneId): LocalDate = Instant.ofEpochSecond(this).atZone(zone).toLocalDate()

internal fun LocalDate.toCivilDate() = CivilDate(year, monthValue, dayOfMonth)
