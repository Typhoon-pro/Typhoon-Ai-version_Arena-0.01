package ai.typhoon.app.ai.skills

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * A tiny, safe arithmetic evaluator for the calculator skill.
 *
 * Why not `javax.script`? It can execute arbitrary Java and is gone from modern
 * Android anyway. This is a hand-written recursive-descent parser: it can only
 * ever compute numbers, with no I/O and no reflection, so a malicious utterance
 * cannot escalate through it.
 *
 * Grammar:
 *   expr    := term (('+' | '-') term)*
 *   term    := unary (('*' | '/' | '%' | '^') unary)*
 *   unary   := ('-' | '+')? power
 *   power   := primary ('^' unary)?
 *   primary := number | '(' expr ')' | func '(' expr ')' | constant
 */
object MathEvaluator {

    private val FUNCTIONS = mapOf<String, (Double) -> Double>(
        "sqrt" to { sqrt(it) },
        "sin" to { sin(it) },
        "cos" to { cos(it) },
        "tan" to { tan(it) },
        "ln" to { ln(it) },
        "log" to { log10(it) },
        "log10" to { log10(it) },
        "abs" to { abs(it) },
    )

    private val CONSTANTS = mapOf(
        "pi" to Math.PI,
        "e" to Math.E,
    )

    /** Returns the value, or null when the expression is not valid maths. */
    fun evaluate(expression: String): Double? {
        val normalized = normalize(expression)
        if (normalized.isBlank()) return null
        return try {
            val parser = Parser(normalized)
            val value = parser.parseExpression()
            parser.skipWhitespace()
            if (parser.hasMore()) null else value.takeIf { !it.isNaN() && !it.isInfinite() }
        } catch (e: Exception) {
            null
        }
    }

    /** Format without trailing ".0" for whole numbers. */
    fun format(value: Double): String {
        if (value == value.toLong().toDouble() && abs(value) < 1e15) {
            return value.toLong().toString()
        }
        val rounded = "%.6f".format(value).trimEnd('0').trimEnd('.')
        return if (rounded.isEmpty()) "0" else rounded
    }

    /**
     * Words people wrap around a calculation. Removed word-by-word (not by
     * prefix) so "what is 5 plus 10" and "hey, calculate 5 plus 10 please"
     * both reduce to an expression.
     */
    private val FILLER = Regex(
        "\\b(?:what|whats|how|much|many|calculate|compute|solve|evaluate|" +
            "tell|me|the|answer|equals|equal|is|please|for|of|and|modulo|mod)\\b",
    )

    /** Convert spoken maths into symbols: "plus", "times", "divided by", "squared". */
    fun normalize(input: String): String {
        // 1) Spoken operators first — "to the power of" contains filler words.
        var text = input.lowercase()
            .replace("×", "*").replace("÷", "/").replace("−", "-")
            .replace("to the power of", "^").replace("raised to", "^")
            .replace("multiplied by", "*").replace("divided by", "/")
            .replace("divide by", "/").replace("percent of", "*0.01*")
            .replace("squared", "^2").replace("cubed", "^3")
            .replace("plus", "+").replace("minus", "-")
            .replace("times", "*").replace("multiply", "*").replace("over", "/")
            .replace("power", "^")
        // "15% of 200" is a percentage, not a modulo. Resolve it before the
        // filler pass removes "of" and leaves "15%200".
        text = text.replace(Regex("(\\d+(?:\\.\\d+)?)\\s*%\\s*of"), "$1*0.01*")
        // 2) Then conversational filler, while words are still separated.
        //    Apostrophes go first: "what's" would otherwise leave a stray "'s".
        text = text.replace("'", "").replace("\u2019", "")
        text = text.replace(FILLER, " ")
        // 3) Finally drop whitespace and thousands separators.
        text = text.replace(Regex("[, ]+"), "")
        return text.trim()
    }

    private class Parser(private val source: String) {
        private var pos = 0

        fun hasMore(): Boolean = pos < source.length

        fun skipWhitespace() {
            while (pos < source.length && source[pos].isWhitespace()) pos++
        }

        fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                skipWhitespace()
                when (peek()) {
                    '+' -> { pos++; value += parseTerm() }
                    '-' -> { pos++; value -= parseTerm() }
                    else -> return value
                }
            }
        }

        private fun parseTerm(): Double {
            var value = parseUnary()
            while (true) {
                skipWhitespace()
                when (peek()) {
                    '*' -> { pos++; value *= parseUnary() }
                    '/' -> {
                        pos++
                        val divisor = parseUnary()
                        if (divisor == 0.0) throw ArithmeticException("Division by zero")
                        value /= divisor
                    }
                    '%' -> {
                        pos++
                        val divisor = parseUnary()
                        if (divisor == 0.0) throw ArithmeticException("Modulo by zero")
                        value %= divisor
                    }
                    else -> return value
                }
            }
        }

        private fun parseUnary(): Double {
            skipWhitespace()
            return when (peek()) {
                '-' -> { pos++; -parseUnary() }
                '+' -> { pos++; parseUnary() }
                else -> parsePower()
            }
        }

        private fun parsePower(): Double {
            val base = parsePrimary()
            skipWhitespace()
            if (peek() == '^') {
                pos++
                return base.pow(parseUnary())
            }
            return base
        }

        private fun parsePrimary(): Double {
            skipWhitespace()
            if (pos >= source.length) throw IllegalArgumentException("Unexpected end")
            val c = source[pos]
            if (c == '(') {
                pos++
                val value = parseExpression()
                skipWhitespace()
                if (peek() != ')') throw IllegalArgumentException("Expected )")
                pos++
                return value
            }
            // Number literal (with optional decimal part).
            if (c.isDigit() || c == '.') {
                val start = pos
                while (pos < source.length && (source[pos].isDigit() || source[pos] == '.')) pos++
                return source.substring(start, pos).toDouble()
            }
            // Identifier: function or constant.
            if (c.isLetter()) {
                val start = pos
                // Allow digits inside identifiers so `log10` is one token, not
                // `log` followed by a stray number.
                while (pos < source.length &&
                    (source[pos].isLetterOrDigit() || source[pos] == '_')
                ) {
                    pos++
                }
                val identifier = source.substring(start, pos)
                skipWhitespace()
                if (peek() == '(') {
                    val fn = FUNCTIONS[identifier] ?: throw IllegalArgumentException("Unknown function $identifier")
                    pos++
                    val arg = parseExpression()
                    skipWhitespace()
                    if (peek() != ')') throw IllegalArgumentException("Expected )")
                    pos++
                    return fn(arg)
                }
                return CONSTANTS[identifier] ?: throw IllegalArgumentException("Unknown symbol $identifier")
            }
            throw IllegalArgumentException("Unexpected character: $c")
        }

        private fun peek(): Char? = if (pos < source.length) source[pos] else null
    }
}
