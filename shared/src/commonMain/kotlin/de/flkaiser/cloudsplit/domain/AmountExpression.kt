package de.flkaiser.cloudsplit.domain

import kotlin.math.round

/**
 * Evaluates an amount as typed, with simple math: "12,50 + 8", "3 × 4,20", "(20 - 5) / 3".
 * Numbers take either decimal separator, and the last separator in a number is the decimal
 * one, so "1.234,50" is 1234.5. Returns null if the text isn't a valid expression.
 */
fun evaluateAmount(text: String): Double? {
    val cleaned = text.filterNot { it.isWhitespace() || it == ' ' || it == ' ' }
    if (cleaned.isEmpty()) return null
    return AmountParser(cleaned).parse()?.takeIf { it.isFinite() }
}

/** True if [text] is more than a plain number, so showing its result helps. */
fun isAmountExpression(text: String): Boolean {
    val trimmed = text.trim()
    // A leading sign alone is just a signed number.
    return trimmed.startsWith("(") || trimmed.drop(1).any { it in OPERATORS }
}

/** Rounds to whole cents. */
fun roundToCents(amount: Double): Double = round(amount * 100) / 100

private const val OPERATORS = "+-−*×x/÷:()"

/** Recursive descent: expression = term (('+'|'-') term)*, term = factor (('*'|'/') factor)*. */
private class AmountParser(private val text: String) {
    private var pos = 0

    fun parse(): Double? {
        val value = expression() ?: return null
        return if (pos == text.length) value else null
    }

    private fun expression(): Double? {
        var value = term() ?: return null
        while (pos < text.length) {
            value = when (text[pos]) {
                '+' -> { pos++; value + (term() ?: return null) }
                '-', '−' -> { pos++; value - (term() ?: return null) }
                else -> return value
            }
        }
        return value
    }

    private fun term(): Double? {
        var value = factor() ?: return null
        while (pos < text.length) {
            value = when (text[pos]) {
                '*', '×', 'x', 'X' -> { pos++; value * (factor() ?: return null) }
                '/', '÷', ':' -> { pos++; value / (factor() ?: return null) }
                else -> return value
            }
        }
        return value
    }

    private fun factor(): Double? {
        if (pos >= text.length) return null
        return when (text[pos]) {
            '-', '−' -> { pos++; factor()?.let { -it } }
            '+' -> { pos++; factor() }
            '(' -> {
                pos++
                val value = expression() ?: return null
                if (pos < text.length && text[pos] == ')') { pos++; value } else null
            }
            else -> number()
        }
    }

    private fun number(): Double? {
        val start = pos
        while (pos < text.length && (text[pos].isDigit() || text[pos] == '.' || text[pos] == ',')) pos++
        return parseNumber(text.substring(start, pos))
    }
}

/** Accepts "12,50", "12.50" and "1.234,50"; the last separator is the decimal one. */
private fun parseNumber(number: String): Double? {
    if (number.none { it.isDigit() }) return null
    val decimalAt = maxOf(number.lastIndexOf(','), number.lastIndexOf('.'))
    val normalized = if (decimalAt < 0) {
        number
    } else {
        number.substring(0, decimalAt).replace(",", "").replace(".", "") + "." + number.substring(decimalAt + 1)
    }
    return normalized.toDoubleOrNull()
}
