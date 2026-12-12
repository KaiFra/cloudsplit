package de.flkaiser.cloudsplit.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AmountExpressionTest {

    @Test
    fun plainNumbersTakeEitherSeparator() {
        assertEquals(12.5, evaluateAmount("12,50"))
        assertEquals(12.5, evaluateAmount(" 12.50 "))
        assertEquals(1234.5, evaluateAmount("1.234,50"))
        assertEquals(1234.5, evaluateAmount("1,234.50"))
        assertEquals(1234.5, evaluateAmount("1 234,50"))
        assertEquals(12.0, evaluateAmount("12"))
        assertEquals(-3.0, evaluateAmount("-3"))
    }

    @Test
    fun simpleMath() {
        assertEquals(20.5, evaluateAmount("12,50+8"))
        assertEquals(4.5, evaluateAmount("12.50 - 8"))
        assertEquals(12.6, evaluateAmount("3 × 4,20")!!, 1e-9)
        assertEquals(12.6, evaluateAmount("3*4.2")!!, 1e-9)
        assertEquals(5.0, evaluateAmount("(20 − 5) ÷ 3"))
        assertEquals(5.0, evaluateAmount("15/3"))
        // Multiplication before addition.
        assertEquals(14.0, evaluateAmount("2+3*4"))
        assertEquals(-1.0, evaluateAmount("2-3"))
        assertEquals(1.0, evaluateAmount("-2+3"))
    }

    @Test
    fun invalidInputIsNull() {
        assertNull(evaluateAmount(""))
        assertNull(evaluateAmount("abc"))
        assertNull(evaluateAmount("12+"))
        assertNull(evaluateAmount("(12+3"))
        assertNull(evaluateAmount("12)"))
        assertNull(evaluateAmount("."))
        assertNull(evaluateAmount("5/0"))
    }

    @Test
    fun recognizesExpressions() {
        assertTrue(isAmountExpression("12,50+8"))
        assertTrue(isAmountExpression("(1)"))
        assertFalse(isAmountExpression("12,50"))
        assertFalse(isAmountExpression("-12"))
        assertFalse(isAmountExpression(""))
    }

    @Test
    fun roundsToCents() {
        assertEquals(3.33, roundToCents(10.0 / 3))
        assertEquals(0.3, roundToCents(0.1 + 0.2))
    }
}
