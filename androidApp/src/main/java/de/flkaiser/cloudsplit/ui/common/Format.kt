package de.flkaiser.cloudsplit.ui.common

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

    fun relativeTime(epochMillis: Long): String =
        DateUtils.getRelativeTimeSpanString(epochMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            .toString()
}
