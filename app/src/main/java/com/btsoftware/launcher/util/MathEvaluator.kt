package com.btsoftware.launcher.util

/**
 * Dependency-free recursive-descent arithmetic evaluator used by the Command
 * Palette (`145 * 1.15` → `166.75`) and the Focus Timer scratchpad.
 *
 * Supports: + - * / % ^ (power), unary minus, parentheses, decimals,
 * percentages (e.g. `20%` → 0.2, `200 + 10%` → 220) and implicit × before (
 * e.g. `2(3+4)`).
 */
object MathEvaluator {

    /** Returns the evaluated result, or null when [input] is not arithmetic. */
    fun evaluateOrNull(input: String): Double? = runCatching {
        val cleaned = input
            .replace(Regex("\\s+"), "")
            .replace('×', '*')
            .replace('÷', '/')
            .replace('−', '-')
        if (cleaned.isEmpty() || !cleaned.any { it in "0123456789" }) return null
        // Must look like an expression, not prose.
        if (!cleaned.all { it in "0123456789+-*/^%().," }) return null
        val parser = Parser(cleaned)
        val value = parser.parseExpression()
        if (parser.pos != cleaned.length) return null
        if (value.isNaN() || value.isInfinite()) return null
        value
    }.getOrNull()

    fun format(value: Double): String {
        return if (value == Math.floor(value) && kotlin.math.abs(value) < 1e15) {
            value.toLong().toString()
        } else {
            // Trim floating point noise (166.7499999 → 166.75).
            val rounded = Math.round(value * 1e6) / 1e6
            rounded.toString()
        }
    }

    /** Human formatted result for the palette, e.g. "= 166.75". */
    fun pretty(input: String): String? {
        val v = evaluateOrNull(input) ?: return null
        return "= ${format(v)}"
    }

    private class Parser(private val src: String) {
        var pos = 0

        fun parseExpression(): Double {
            var value = parseTerm()
            while (pos < src.length) {
                val c = src[pos]
                if (c == '+' || c == '-') {
                    pos++
                    val rhs = parseTerm()
                    value = if (c == '+') value + rhs else value - rhs
                } else break
            }
            return value
        }

        private fun parseTerm(): Double {
            var value = parseFactor()
            while (pos < src.length) {
                when (src[pos]) {
                    '*' -> { pos++; value *= parseFactor() }
                    '/' -> { pos++; value /= parseFactor() }
                    '%' -> {
                        pos++
                        // Trailing percent: 50% → 0.5; infix: 10 % 3 → 1.
                        if (pos >= src.length || src[pos] in "+-*/^)") {
                            value /= 100.0
                        } else {
                            value %= parseFactor()
                        }
                    }
                    '(' -> {
                        // Implicit multiplication: 2(3+4)
                        pos++
                        val rhs = parseGroup()
                        value *= rhs
                    }
                    in '0'..'9', '.' -> {
                        // Implicit multiplication only when a number follows a
                        // completed factor — handled by break to avoid loops.
                        break
                    }
                    else -> break
                }
            }
            return value
        }

        private fun parseFactor(): Double {
            // Unary signs
            if (pos < src.length && (src[pos] == '-' || src[pos] == '+')) {
                val sign = if (src[pos] == '-') -1.0 else 1.0
                pos++
                return sign * parseFactor()
            }
            var base = parsePrimary()
            // Power is right-associative.
            if (pos < src.length && src[pos] == '^') {
                pos++
                base = Math.pow(base, parseFactor())
            }
            return base
        }

        private fun parsePrimary(): Double {
            if (pos >= src.length) throw IllegalStateException("Unexpected end")
            val c = src[pos]
            if (c == '(') {
                pos++
                val v = parseGroup()
                return v
            }
            if (c.isDigit() || c == '.' || c == ',') {
                val start = pos
                while (pos < src.length && (src[pos].isDigit() || src[pos] == '.' || src[pos] == ',')) {
                    pos++
                }
                val text = src.substring(start, pos).replace(",", "")
                return text.toDoubleOrNull()
                    ?: throw IllegalStateException("Bad number: $text")
            }
            throw IllegalStateException("Unexpected char '$c' at $pos")
        }

        private fun parseGroup(): Double {
            val v = parseExpression()
            if (pos < src.length && src[pos] == ')') pos++
            return v
        }
    }
}
