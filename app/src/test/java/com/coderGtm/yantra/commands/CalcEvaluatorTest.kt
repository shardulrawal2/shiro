package com.coderGtm.yantra.commands.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalcEvaluatorTest {

    @Test
    fun `operator precedence, parentheses, and right-associative exponentiation`() {
        assertValue("14", "2 + 3 * 4")
        assertValue("20", "(2 + 3) * 4")
        assertValue("512", "2 ^ 3 ^ 2")
        assertValue("7", "-5 + 12")
        assertValue("4", "--4")
        assertValue("1", "10 % 3")
        assertValue("3", "7.5 / 2.5")
    }

    @Test
    fun `math functions and constants evaluate accurately`() {
        assertValue("4", "sqrt(16)")
        assertValue("0", "sin(0)")
        assertValue("1", "cos(0)")
        assertValue("2", "log(100)")
        assertValue("1", "ln(e)")
        assertValue("9", "abs(-9)")

        val piResult = CalcEvaluator.evaluate("pi * 2") as CalcEvaluator.CalcResult.Value
        assertEquals(kotlin.math.PI * 2.0, piResult.number, 1e-6)
    }

    @Test
    fun `division by zero and malformed inputs return crisp error results`() {
        val divZero = CalcEvaluator.evaluate("10 / (5 - 5)")
        assertTrue(divZero is CalcEvaluator.CalcResult.Error)
        assertTrue((divZero as CalcEvaluator.CalcResult.Error).message.contains("Division by zero"))

        assertTrue(CalcEvaluator.evaluate("sqrt(-1)") is CalcEvaluator.CalcResult.Error)
        assertTrue(CalcEvaluator.evaluate("log(0)") is CalcEvaluator.CalcResult.Error)
        assertTrue(CalcEvaluator.evaluate("(2 + 3") is CalcEvaluator.CalcResult.Error)
        assertTrue(CalcEvaluator.evaluate("foo(10)") is CalcEvaluator.CalcResult.Error)
        assertTrue(CalcEvaluator.evaluate("   ") is CalcEvaluator.CalcResult.Error)
    }

    private fun assertValue(expectedFormatted: String, expr: String) {
        val result = CalcEvaluator.evaluate(expr)
        assertTrue("Expected Value for '$expr' but got $result", result is CalcEvaluator.CalcResult.Value)
        assertEquals(expectedFormatted, (result as CalcEvaluator.CalcResult.Value).formatted)
    }
}
