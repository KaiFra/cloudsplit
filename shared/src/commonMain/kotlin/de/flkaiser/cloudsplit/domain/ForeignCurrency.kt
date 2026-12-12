package de.flkaiser.cloudsplit.domain

import kotlin.math.abs
import kotlin.math.roundToLong

/** One of a project's extra currencies: 1 unit of it is [exchangeRate] units of the main currency. */
data class Currency(val name: String, val exchangeRate: Double)

/** An amount in a foreign currency, as Cospend notes it at the end of a bill's what: "Dinner (42.00 USD)". */
data class ForeignAmount(val amount: Double, val currency: Currency) {
    /** In the project's main currency, rounded to cents. */
    val converted: Double get() = roundToCents(amount * currency.exchangeRate)

    /** Like Cospend's web UI: two decimals with a dot. */
    val note: String get() = "(${formatTwoDecimals(amount)} ${currency.name})"
}

/** Like Cospend: drops earlier notes and appends the new one. */
fun withForeignAmount(what: String, foreign: ForeignAmount, currencies: List<Currency>): String =
    "${withoutForeignAmounts(what, currencies)} ${foreign.note}"

/** Removes notes like " (42.00 USD)" for any of [currencies], as Cospend does before converting again. */
fun withoutForeignAmounts(what: String, currencies: List<Currency>): String =
    currencies.fold(what) { text, currency -> text.replace(noteRegex(currency), "") }.trim()

/**
 * The foreign amount a bill was entered in, if its what ends with a note for one of [currencies]
 * that still matches [amount] at today's rate. Otherwise null, so the bill is edited in the main currency.
 */
fun foreignAmountOf(what: String, amount: Double, currencies: List<Currency>): ForeignAmount? =
    currencies.firstNotNullOfOrNull { currency ->
        val match = Regex("${noteRegex(currency).pattern}$").find(what.trimEnd()) ?: return@firstNotNullOfOrNull null
        ForeignAmount(match.groupValues[1].toDouble(), currency)
    }?.takeIf { abs(it.converted - amount) < 0.005 }

private fun noteRegex(currency: Currency) = Regex(""" ?\((\d+\.?\d*) ${Regex.escape(currency.name)}\)""")

private fun formatTwoDecimals(amount: Double): String {
    val cents = (abs(amount) * 100).roundToLong()
    val sign = if (amount < 0 && cents != 0L) "-" else ""
    return "$sign${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
}
