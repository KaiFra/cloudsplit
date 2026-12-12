package de.flkaiser.cloudsplit.ui.common

import android.icu.text.DisplayContext
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import android.text.format.DateUtils
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object Format {
    private val number: NumberFormat
        get() = NumberFormat.getNumberInstance().apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }

    /** Cospend's currency name is free text like "€" or "EUR", so it is appended as is. */
    fun money(amount: Double, currencyName: String): String {
        val value = number.format(amount)
        return if (currencyName.isBlank()) value else "$value $currencyName"
    }

    fun cents(cents: Long, currencyName: String): String = money(cents / 100.0, currencyName)

    fun date(epochSeconds: Long): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .format(Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()))

    /**
     * e.g. "5 minutes ago", written for the middle of a sentence: German's "Vor 5 Minuten" from DateUtils
     * would keep its capital. Older than a month, the date (e.g. "Dec 12").
     */
    fun relativeTime(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
        val minutes = ((now - epochMillis) / DateUtils.MINUTE_IN_MILLIS).coerceAtLeast(0)
        val formatter = RelativeDateTimeFormatter.getInstance(
            ULocale.getDefault(), null, RelativeDateTimeFormatter.Style.LONG,
            DisplayContext.CAPITALIZATION_FOR_MIDDLE_OF_SENTENCE,
        )
        val (amount, unit) = when {
            minutes < 60 -> minutes to RelativeDateTimeFormatter.RelativeUnit.MINUTES
            minutes < 24 * 60 -> minutes / 60 to RelativeDateTimeFormatter.RelativeUnit.HOURS
            minutes < 30 * 24 * 60 -> minutes / (24 * 60) to RelativeDateTimeFormatter.RelativeUnit.DAYS
            else -> return DateUtils.getRelativeTimeSpanString(epochMillis, now, DateUtils.DAY_IN_MILLIS).toString()
        }
        return formatter.format(amount.toDouble(), RelativeDateTimeFormatter.Direction.LAST, unit)
    }
}
