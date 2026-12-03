package com.rgfs.chatui.tools

import kotlin.math.E
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

class CalculatorException(message: String) : Exception(message)

/**
 * Evaluates arithmetic for the `calculate` tool: + − × ÷ ^ %, parentheses, unary minus, pi and e,
 * and sqrt, abs, round, floor, ln, log, sin, cos, tan. Small models get arithmetic wrong; this
 * doesn't. Nothing but arithmetic is evaluated.
 */
object Calculator {
    fun evaluate(expression: String): Double {
        val parser = Parser(normalize(expression))
        val value = parser.expression()
        parser.skipSpaces()
        if (!parser.done) throw CalculatorException("Unexpected “${parser.rest}”.")
        if (value.isNaN() || value.isInfinite()) throw CalculatorException("The result isn't a finite number.")
        return value
    }

    /** "12", "0.5", "3.333333333333", without float noise like 0.30000000000000004. */
    fun format(value: Double): String {
        val rounded = round(value * 1e10) / 1e10
        return if (rounded == floor(rounded) && abs(rounded) < 1e15) rounded.toLong().toString() else rounded.toString()
    }

    private fun normalize(text: String) = text
        .replace('×', '*').replace('÷', '/').replace('−', '-').replace('–', '-')
        .replace(Regex("(?<=\\d),(?=\\d{3}\\b)"), "")

    private class Parser(val text: String) {
        var pos = 0
        val done get() = pos >= text.length
        val rest get() = text.substring(pos)

        fun skipSpaces() {
            while (!done && text[pos].isWhitespace()) pos++
        }

        fun eat(c: Char): Boolean {
            skipSpaces()
            if (!done && text[pos] == c) {
                pos++
                return true
            }
            return false
        }

        fun expression(): Double {
            var v = term()
            while (true) {
                v = when {
                    eat('+') -> v + term()
                    eat('-') -> v - term()
                    else -> return v
                }
            }
        }

        fun term(): Double {
            var v = power()
            while (true) {
                v = when {
                    eat('*') -> v * power()
                    eat('/') -> power().let { d -> if (d == 0.0) throw CalculatorException("Division by zero.") else v / d }
                    eat('%') -> v % power()
                    else -> return v
                }
            }
        }

        fun power(): Double {
            val base = unary()
            return if (eat('^')) base.pow(power()) else base
        }

        fun unary(): Double = when {
            eat('-') -> -unary()
            eat('+') -> unary()
            else -> atom()
        }

        fun atom(): Double {
            skipSpaces()
            if (eat('(')) {
                val v = expression()
                if (!eat(')')) throw CalculatorException("Missing “)”.")
                return v
            }
            if (!done && (text[pos].isDigit() || text[pos] == '.')) {
                val start = pos
                while (!done && (text[pos].isDigit() || text[pos] == '.')) pos++
                if (!done && (text[pos] == 'e' || text[pos] == 'E') && pos + 1 < text.length && (text[pos + 1].isDigit() || text[pos + 1] == '-')) {
                    pos += 2
                    while (!done && text[pos].isDigit()) pos++
                }
                return text.substring(start, pos).toDoubleOrNull() ?: throw CalculatorException("Bad number “${text.substring(start, pos)}”.")
            }
            if (!done && text[pos].isLetter()) {
                val start = pos
                while (!done && text[pos].isLetter()) pos++
                val name = text.substring(start, pos).lowercase()
                when (name) {
                    "pi" -> return PI
                    "e" -> return E
                }
                if (!eat('(')) throw CalculatorException("Unknown name “$name”.")
                val arg = expression()
                if (!eat(')')) throw CalculatorException("Missing “)”.")
                return when (name) {
                    "sqrt" -> sqrt(arg)
                    "abs" -> abs(arg)
                    "round" -> round(arg)
                    "floor" -> floor(arg)
                    "ln" -> ln(arg)
                    "log" -> log10(arg)
                    "sin" -> sin(arg)
                    "cos" -> cos(arg)
                    "tan" -> tan(arg)
                    else -> throw CalculatorException("Unknown function “$name”.")
                }
            }
            throw CalculatorException(if (done) "The expression ends too early." else "Unexpected “${text[pos]}”.")
        }
    }
}
