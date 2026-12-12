package de.flkaiser.cloudsplit.domain

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Writes a project as CSV in the format of Cospend's own export (CospendService::getJsonProject in
 * julien-nc/cospend-nc), so the file can be imported into Cospend again or opened in a spreadsheet.
 */
object CospendCsv {

    data class Member(val name: String, val weight: Double, val activated: Boolean, val color: String?)

    data class Bill(
        val what: String,
        val amount: Double,
        /** Unix seconds */
        val timestamp: Long,
        val payer: Member,
        val owerNames: List<String>,
        /** Cospend's repeat code, "n" for none. */
        val repeat: String,
        val repeatFreq: Long = 1,
        /** YYYY-MM-DD, null for forever */
        val repeatUntil: String? = null,
        val repeatAllActive: Boolean = false,
        /** 0 for none */
        val categoryId: Long,
        /** 0 for none */
        val paymentModeId: Long,
        val comment: String,
    )

    /** Categories and payment modes share one shape. */
    data class Category(val id: Long, val name: String, val icon: String?, val color: String?)

    fun export(
        members: List<Member>,
        bills: List<Bill>,
        categories: List<Category> = emptyList(),
        paymentModes: List<Category> = emptyList(),
        currencyName: String = "",
        /** Extra currencies with their exchange rate to the main one. */
        currencies: List<Pair<String, Double>> = emptyList(),
    ): String = buildString {
        // Excel reads CSV as the system's ANSI code page unless the file starts with a UTF-8 byte order
        // mark, which turns umlauts into "Ã¤". Cospend's import doesn't strip the mark, so it must not stick
        // to a column name it needs: it goes into an extra unnamed first column of the currency section,
        // which Cospend ignores.
        append(BOM).append(",currencyname,exchange_rate\n")
        if (currencyName.isNotBlank()) append(',').append(quote(currencyName)).append(",1\n")
        for ((name, rate) in currencies) append(',').append(quote(name)).append(',').append(number(rate)).append('\n')

        append("\nname,weight,active,color\n")
        for (member in members) {
            append(quote(member.name)).append(',')
                .append(number(member.weight)).append(',')
                .append(if (member.activated) 1 else 0).append(',')
                .append(quote(member.color ?: "#000000")).append('\n')
        }

        append("\nwhat,amount,date,timestamp,payer_name,payer_weight,payer_active,owers,repeat,repeatfreq,")
        append("repeatallactive,repeatuntil,categoryid,paymentmode,paymentmodeid,comment,deleted\n")
        for (bill in bills) {
            append(quote(bill.what)).append(',')
                .append(number(bill.amount)).append(',')
                .append(isoDate(bill.timestamp)).append(',')
                .append(bill.timestamp).append(',')
                .append(quote(bill.payer.name)).append(',')
                .append(number(bill.payer.weight)).append(',')
                .append(if (bill.payer.activated) 1 else 0).append(',')
                .append(quote(bill.owerNames.joinToString(","))).append(',')
                .append(bill.repeat).append(',')
                .append(bill.repeatFreq).append(',')
                .append(if (bill.repeatAllActive) 1 else 0).append(',')
                .append(bill.repeatUntil.orEmpty()).append(',')
                .append(bill.categoryId).append(",n,")
                .append(bill.paymentModeId).append(',')
                .append(quote(urlEncode(bill.comment))).append(",0\n")
        }

        if (categories.isNotEmpty()) {
            append("\ncategoryname,categoryid,icon,color\n")
            categories.forEach { appendCategory(it) }
        }
        if (paymentModes.isNotEmpty()) {
            append("\npaymentmodename,paymentmodeid,icon,color\n")
            paymentModes.forEach { appendCategory(it) }
        }
    }

    /** UTF-8 byte order mark, see [export]. */
    const val BOM = "\uFEFF"

    private fun StringBuilder.appendCategory(category: Category) {
        append(quote(category.name)).append(',')
            .append(category.id).append(',')
            .append(quote(category.icon.orEmpty())).append(',')
            .append(quote(category.color.orEmpty())).append('\n')
    }

    private fun quote(text: String) = "\"" + text.replace("\"", "\"\"") + "\""

    /** Like PHP's strval of a float: no trailing zeros, at most two decimals. */
    internal fun number(value: Double): String {
        val cents = (value * 100).roundToLong()
        val sign = if (cents < 0) "-" else ""
        val whole = abs(cents) / 100
        val fraction = abs(cents) % 100
        return when {
            fraction == 0L -> "$sign$whole"
            fraction % 10 == 0L -> "$sign$whole.${fraction / 10}"
            else -> "$sign$whole.${fraction.toString().padStart(2, '0')}"
        }
    }

    /** `YYYY-MM-DD` in UTC, as PHP's DateTime from a timestamp. */
    internal fun isoDate(epochSeconds: Long): String {
        // Civil date from days since 1970-01-01 (Howard Hinnant's algorithm).
        val days = epochSeconds.floorDiv(86_400L) + 719_468
        val era = days.floorDiv(146_097L)
        val dayOfEra = days - era * 146_097
        val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
        val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val mp = (5 * dayOfYear + 2) / 153
        val day = dayOfYear - (153 * mp + 2) / 5 + 1
        val month = if (mp < 10) mp + 3 else mp - 9
        val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0
        return "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
    }

    /** Like PHP's urlencode, which Cospend uses for comments: spaces become "+". */
    internal fun urlEncode(text: String): String = buildString {
        for (byte in text.encodeToByteArray()) {
            val c = byte.toInt() and 0xff
            when {
                c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
                    c == '-'.code || c == '_'.code || c == '.'.code -> append(c.toChar())
                c == ' '.code -> append('+')
                else -> append('%').append(HEX[c shr 4]).append(HEX[c and 0xf])
            }
        }
    }

    private const val HEX = "0123456789ABCDEF"
}
