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

    @Test
    fun alternativeOperatorSigns() {
        assertEquals(6.0, evaluateAmount("2x3"))
        assertEquals(6.0, evaluateAmount("2X3"))
        assertEquals(3.0, evaluateAmount("9:3"))
        assertEquals(6.0, evaluateAmount("10−4"))
        assertEquals(6.0, evaluateAmount("10 - 4"))
    }

    @Test
    fun nestedParenthesesAndSigns() {
        assertEquals(9.0, evaluateAmount("((1+2))*3"))
        assertEquals(-5.0, evaluateAmount("-(2+3)"))
        assertEquals(3.0, evaluateAmount("--3"))
        assertEquals(5.0, evaluateAmount("+5"))
        assertEquals(4.0, evaluateAmount("2*-(-2)"))
        // Same precedence goes left to right.
        assertEquals(1.0, evaluateAmount("8/4/2"))
        assertEquals(5.0, evaluateAmount("10-3-2"))
        assertEquals(1.0, evaluateAmount("1/3*3")!!, 1e-9)
    }

    @Test
    fun moreInvalidInput() {
        assertNull(evaluateAmount("()"))
        assertNull(evaluateAmount("0/0"))
        assertNull(evaluateAmount("1e5"))
        assertNull(evaluateAmount("12 €"))
        assertNull(evaluateAmount("2**3"))
        assertNull(evaluateAmount("   "))
    }

    @Test
    fun plainNumbersAreNoExpressions() {
        assertFalse(isAmountExpression(" 12 "))
        assertFalse(isAmountExpression("1.234,50"))
        assertFalse(isAmountExpression("−5"))
        assertTrue(isAmountExpression("2x3"))
        assertTrue(isAmountExpression("10:2"))
        assertTrue(isAmountExpression("5−1"))
    }

    @Test
    fun roundsUpAndNegatives() {
        assertEquals(20.0, roundToCents(19.999))
        assertEquals(-3.33, roundToCents(-10.0 / 3))
        assertEquals(12.0, roundToCents(12.0))
    }
}
