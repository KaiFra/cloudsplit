package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class CospendCsvTest {

    @Test
    fun numbersLookLikePhps() {
        assertEquals("30", CospendCsv.number(30.0))
        assertEquals("12.5", CospendCsv.number(12.5))
        assertEquals("0.3", CospendCsv.number(0.1 + 0.2))
        assertEquals("7.05", CospendCsv.number(7.05))
        assertEquals("-4.2", CospendCsv.number(-4.2))
    }

    @Test
    fun datesAreUtc() {
        assertEquals("1970-01-01", CospendCsv.isoDate(0))
        assertEquals("2023-11-14", CospendCsv.isoDate(1700000000))
        assertEquals("2024-02-29", CospendCsv.isoDate(1709164800))
        assertEquals("1969-12-31", CospendCsv.isoDate(-1))
    }

    @Test
    fun commentsAreUrlEncoded() {
        assertEquals("Hello+world%21+%C3%A4", CospendCsv.urlEncode("Hello world! ä"))
    }

    @Test
    fun exportsMembersBillsAndCategories() {
        val alice = CospendCsv.Member("Alice", 1.0, true, "#ff0010")
        val bob = CospendCsv.Member("Bob \"B\"", 0.5, false, null)
        val csv = CospendCsv.export(
            members = listOf(alice, bob),
            bills = listOf(
                CospendCsv.Bill("Pizza, large", 30.0, 1700000000, alice, listOf("Alice", "Bob \"B\""), "n", 5, 0, "yummy"),
            ),
            categories = listOf(CospendCsv.Category(5, "Food", "🍕", "#ff0000")),
            currencyName = "€",
        )

        // Not a raw string: the doubled quotes would end it.
        val expected = listOf(
            "\uFEFF,currencyname,exchange_rate",
            ",\"€\",1",
            "",
            "name,weight,active,color",
            "\"Alice\",1,1,\"#ff0010\"",
            "\"Bob \"\"B\"\"\",0.5,0,\"#000000\"",
            "",
            "what,amount,date,timestamp,payer_name,payer_weight,payer_active,owers,repeat,repeatfreq,repeatallactive," +
                "repeatuntil,categoryid,paymentmode,paymentmodeid,comment,deleted",
            "\"Pizza, large\",30,2023-11-14,1700000000,\"Alice\",1,1,\"Alice,Bob \"\"B\"\"\",n,1,0,,5,n,0,\"yummy\",0",
            "",
            "categoryname,categoryid,icon,color",
            "\"Food\",5,\"🍕\",\"#ff0000\"",
            "",
        ).joinToString("\n")
        assertEquals(expected, csv)
    }

    @Test
    fun startsWithByteOrderMarkOutsideCospendsColumnNames() {
        val csv = CospendCsv.export(members = emptyList(), bills = emptyList())
        assertTrue(csv.startsWith("\uFEFF,currencyname,exchange_rate\n\nname,weight,active,color\n"), csv)
    }

    @Test
    fun exportsRepetitionPaymentModesAndCurrencies() {
        val alice = CospendCsv.Member("Alice", 1.0, true, "#ff0010")
        val csv = CospendCsv.export(
            members = listOf(alice),
            bills = listOf(
                CospendCsv.Bill(
                    "Rent", 800.0, 1700000000, alice, listOf("Alice"), "m", 0, 2, "",
                    repeatFreq = 2, repeatUntil = "2027-06-30", repeatAllActive = true,
                ),
            ),
            categories = listOf(CospendCsv.Category(7, "Home", null, null)),
            paymentModes = listOf(CospendCsv.Category(2, "Card", "💳", "#00ff00")),
            currencyName = "€",
            currencies = listOf("USD" to 0.92, "CHF" to 1.0),
        ).lines()

        assertEquals(listOf("\uFEFF,currencyname,exchange_rate", ",\"€\",1", ",\"USD\",0.92", ",\"CHF\",1", ""), csv.take(5))
        assertTrue(csv.contains("\"Rent\",800,2023-11-14,1700000000,\"Alice\",1,1,\"Alice\",m,2,1,2027-06-30,0,n,2,\"\",0"), "$csv")
        assertTrue(csv.contains("\"Home\",7,\"\",\"\""), "$csv")
        val modes = csv.indexOf("paymentmodename,paymentmodeid,icon,color")
        assertTrue(modes > csv.indexOf("categoryname,categoryid,icon,color"), "$csv")
        assertEquals("\"Card\",2,\"💳\",\"#00ff00\"", csv[modes + 1])
    }

    @Test
    fun leavesOutEmptySections() {
        val csv = CospendCsv.export(members = emptyList(), bills = emptyList(), currencyName = " ")
        assertFalse(csv.contains("categoryname"), csv)
        assertFalse(csv.contains("paymentmodename"), csv)
        assertTrue(csv.startsWith("\uFEFF,currencyname,exchange_rate\n\n"), csv)
    }

    @Test
    fun numbersRoundToCents() {
        assertEquals("1234567.89", CospendCsv.number(1234567.891))
        assertEquals("1", CospendCsv.number(0.999))
        assertEquals("0", CospendCsv.number(-0.001))
        assertEquals("-0.05", CospendCsv.number(-0.05))
        assertEquals("0", CospendCsv.number(0.0))
    }

    @Test
    fun urlEncodingMatchesPhp() {
        assertEquals("a-b_c.d%7E", CospendCsv.urlEncode("a-b_c.d~"))
        assertEquals("1%2B1%3D2+%26+more", CospendCsv.urlEncode("1+1=2 & more"))
        assertEquals("line%0Abreak", CospendCsv.urlEncode("line\nbreak"))
        assertEquals("%E2%82%AC", CospendCsv.urlEncode("€"))
        assertEquals("%22%2C%22", CospendCsv.urlEncode("\",\""))
        assertEquals("", CospendCsv.urlEncode(""))
    }

    @Test
    fun moreDates() {
        assertEquals("2000-03-01", CospendCsv.isoDate(951868800))
        assertEquals("2038-01-19", CospendCsv.isoDate(2147483647))
        assertEquals("1969-01-01", CospendCsv.isoDate(-86400L * 365))
        // The last second of a day is still that day.
        assertEquals("2023-11-14", CospendCsv.isoDate(1700006399))
        assertEquals("2023-11-15", CospendCsv.isoDate(1700006400))
    }
}
