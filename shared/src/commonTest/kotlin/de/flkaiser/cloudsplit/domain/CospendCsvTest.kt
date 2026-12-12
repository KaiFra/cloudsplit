package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
}
