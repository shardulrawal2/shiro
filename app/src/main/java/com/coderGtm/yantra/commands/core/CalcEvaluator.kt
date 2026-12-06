package com.coderGtm.yantra.commands.core

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure Kotlin recursive-descent arithmetic evaluator supporting +, -, *, /, %, ^,
 * parentheses, unary signs, constants (pi, e), and functions (sqrt, sin, cos, tan, log, ln, abs).
 */
object CalcEvaluator {

    sealed class CalcResult {
        data class Value(val number: Double, val formatted: String) : CalcResult()
        data class Error(val message: String) : CalcResult()
    }

    fun evaluate(expression: String): CalcResult {
        val raw = expression.trim()
        if (raw.isEmpty()) {
            return CalcResult.Error("Usage: calc <expression>")
        }
        return try {
            val parser = Parser(raw)
            val value = parser.parseExpression()
            parser.skipWhitespace()
            if (!parser.isAtEnd()) {
                return CalcResult.Error("Unexpected character '${parser.peek()}' in expression.")
            }
            if (value.isNaN() || value.isInfinite()) {
                return CalcResult.Error("Result is undefined or infinite.")
            }
            CalcResult.Value(value, formatNumber(value))
        } catch (e: IllegalArgumentException) {
            CalcResult.Error(e.message ?: "Invalid arithmetic expression.")
        }
    }

    internal fun formatNumber(value: Double): String {
        val normalized = if (abs(value) < 1e-12) 0.0 else value
        val bd = BigDecimal.valueOf(normalized).setScale(10, RoundingMode.HALF_UP).stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain == "-0") "0" else plain
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= src.length
        fun peek(): Char = src[pos]

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }

        private fun consumeIf(expected: Char): Boolean {
            skipWhitespace()
            if (pos < src.length && src[pos] == expected) {
                pos++
                return true
            }
            return false
        }

        // expr := term (('+' | '-') term)*
        fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                left = when {
                    consumeIf('+') -> left + parseTerm()
                    consumeIf('-') -> left - parseTerm()
                    else -> return left
                }
            }
        }

        // term := power (('*' | '/' | '%') power)*
        private fun parseTerm(): Double {
            var left = parsePower()
            while (true) {
                left = when {
                    consumeIf('*') -> left * parsePower()
                    consumeIf('/') -> {
                        val denom = parsePower()
                        if (denom == 0.0) throw IllegalArgumentException("Division by zero.")
                        left / denom
                    }
                    consumeIf('%') -> {
                        val denom = parsePower()
                        if (denom == 0.0) throw IllegalArgumentException("Modulo by zero.")
                        left % denom
                    }
                    else -> return left
                }
            }
        }

        // power := unary ('^' power)?  (right-associative)
        private fun parsePower(): Double {
            val base = parseUnary()
            return if (consumeIf('^')) {
                val exp = parsePower()
                base.pow(exp)
            } else {
                base
            }
        }

        // unary := ('+' | '-') unary | primary
        private fun parseUnary(): Double {
            return when {
                consumeIf('+') -> parseUnary()
                consumeIf('-') -> -parseUnary()
                else -> parsePrimary()
            }
        }

        // primary := '(' expr ')' | number | identifier ('(' expr ')')?
        private fun parsePrimary(): Double {
            skipWhitespace()
            if (isAtEnd()) {
                throw IllegalArgumentException("Unexpected end of expression.")
            }

            if (consumeIf('(')) {
                val inner = parseExpression()
                if (!consumeIf(')')) {
                    throw IllegalArgumentException("Missing closing parenthesis ')'.")
                }
                return inner
            }

            val ch = peek()
            if (ch.isDigit() || ch == '.') {
                return parseNumber()
            }
            if (ch.isLetter()) {
                return parseIdentifierOrFunction()
            }

            throw IllegalArgumentException("Unexpected token '$ch' at position $pos.")
        }

        private fun parseNumber(): Double {
            val start = pos
            var dotSeen = false
            while (pos < src.length) {
                val ch = src[pos]
                if (ch.isDigit()) {
                    pos++
                } else if (ch == '.' && !dotSeen) {
                    dotSeen = true
                    pos++
                } else {
                    break
                }
            }
            val token = src.substring(start, pos)
            return token.toDoubleOrNull()
                ?: throw IllegalArgumentException("Invalid number '$token'.")
        }

        private fun parseIdentifierOrFunction(): Double {
            val start = pos
            while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) {
                pos++
            }
            val name = src.substring(start, pos).lowercase()
            skipWhitespace()
            if (consumeIf('(')) {
                val arg = parseExpression()
                if (!consumeIf(')')) {
                    throw IllegalArgumentException("Missing ')' after '$name(...)'.")
                }
                return when (name) {
                    "sqrt" -> {
                        if (arg < 0.0) throw IllegalArgumentException("Cannot take sqrt of negative number.")
                        sqrt(arg)
                    }
                    "sin" -> sin(arg)
                    "cos" -> cos(arg)
                    "tan" -> tan(arg)
                    "log" -> {
                        if (arg <= 0.0) throw IllegalArgumentException("Logarithm domain error (must be > 0).")
                        log10(arg)
                    }
                    "ln" -> {
                        if (arg <= 0.0) throw IllegalArgumentException("Natural log domain error (must be > 0).")
                        ln(arg)
                    }
                    "abs" -> abs(arg)
                    else -> throw IllegalArgumentException("Unknown function '$name'.")
                }
            }

            return when (name) {
                "pi" -> PI
                "e" -> kotlin.math.E
                else -> throw IllegalArgumentException("Unknown identifier '$name'.")
            }
        }
    }
}
