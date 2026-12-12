package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForeignCurrencyTest {

    private val usd = Currency("USD", 0.92)
    private val chf = Currency("CHF", 1.05)
    private val currencies = listOf(usd, chf)

    @Test
    fun convertsToMainCurrency() {
        assertEquals(38.64, ForeignAmount(42.0, usd).converted)
        assertEquals(11.5, ForeignAmount(12.5, Currency("X", 0.92)).converted)
    }

    @Test
    fun notesTheAmountLikeCospend() {
        assertEquals("Dinner (42.00 USD)", withForeignAmount("Dinner", ForeignAmount(42.0, usd), currencies))
        assertEquals("Dinner (12.35 USD)", withForeignAmount("Dinner", ForeignAmount(12.346, usd), currencies))
        // Converting again replaces the old note.
        assertEquals("Dinner (10.00 CHF)", withForeignAmount("Dinner (42.00 USD)", ForeignAmount(10.0, chf), currencies))
    }

    @Test
    fun removesNotes() {
        assertEquals("Dinner", withoutForeignAmounts("Dinner (42.00 USD)", currencies))
        assertEquals("Dinner (with Bob)", withoutForeignAmounts("Dinner (with Bob)", currencies))
        assertEquals("Dinner (42.00 JPY)", withoutForeignAmounts("Dinner (42.00 JPY)", currencies))
    }

    @Test
    fun findsTheForeignAmountOfABill() {
        assertEquals(ForeignAmount(42.0, usd), foreignAmountOf("Dinner (42.00 USD)", 38.64, currencies))
        assertEquals(ForeignAmount(10.0, chf), foreignAmountOf("Taxi (10 CHF) ", 10.5, currencies))
        // The rate changed since, so the bill is edited in the main currency.
        assertNull(foreignAmountOf("Dinner (42.00 USD)", 40.0, currencies))
        assertNull(foreignAmountOf("Dinner (42.00 USD) for Bob", 38.64, currencies))
        assertNull(foreignAmountOf("Dinner", 38.64, currencies))
    }
}
