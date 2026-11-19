package dev.twinshot

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Number and string formatting with Python's semantics, so messages and
 * reports read the same as the reference implementation: correctly rounded
 * half-to-even on the exact binary value, and `repr` quoting of strings.
 */
object Py {
    private fun negative(x: Double) = x < 0 || (x == 0.0 && 1.0 / x < 0)

    /** `round(x, digits)`. */
    fun round(x: Double, digits: Int): Double {
        if (x.isNaN() || x.isInfinite()) return x
        val r = BigDecimal(x).setScale(digits, RoundingMode.HALF_EVEN).toDouble()
        return if (r == 0.0 && negative(x)) -0.0 else r
    }

    /** `round(x)` to an int. */
    fun roundInt(x: Double): Long = kotlin.math.round(x).toLong()

    /** `f"{x:.{digits}f}"`, with `+` when [plus]. */
    fun fixed(x: Double, digits: Int, plus: Boolean = false): String {
        val text = BigDecimal(x).setScale(digits, RoundingMode.HALF_EVEN).abs().toPlainString()
        val sign = if (negative(x)) "-" else if (plus) "+" else ""
        return sign + text
    }

    /** `f"{x:.0%}"`. */
    fun percent(x: Double): String = fixed(x * 100, 0) + "%"

    /** `f"{n:+d}"`. */
    fun signed(n: Int): String = if (n >= 0) "+$n" else "$n"

    /** `f"{x:g}"` for the small constants used in messages. */
    fun g(x: Double): String {
        val text = BigDecimal(x).round(java.math.MathContext(6, RoundingMode.HALF_EVEN)).stripTrailingZeros().toPlainString()
        return if (text == "0" && negative(x)) "-0" else text
    }

    /** `repr(s)` of a str. */
    fun repr(s: String): String {
        val quote = if (s.contains('\'') && !s.contains('"')) '"' else '\''
        val out = StringBuilder().append(quote)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp == '\\'.code -> out.append("\\\\")
                cp == quote.code -> out.append('\\').append(quote)
                cp == '\n'.code -> out.append("\\n")
                cp == '\r'.code -> out.append("\\r")
                cp == '\t'.code -> out.append("\\t")
                cp < 0x20 || cp == 0x7f -> out.append("\\x%02x".format(cp))
                !printable(cp) -> out.append(if (cp <= 0xff) "\\x%02x".format(cp) else if (cp <= 0xffff) "\\u%04x".format(cp) else "\\U%08x".format(cp))
                else -> out.appendCodePoint(cp)
            }
        }
        return out.append(quote).toString()
    }

    /** `repr(tuple_of_str)`. */
    fun reprTuple(items: List<String>): String = items.joinToString(", ", "(", if (items.size == 1) ",)" else ")") { repr(it) }

    /** Python's `str.isprintable` for one code point (space is printable). */
    private fun printable(cp: Int): Boolean {
        if (cp == ' '.code) return true
        return when (Character.getType(cp).toByte()) {
            Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
            Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SPACE_SEPARATOR -> false
            else -> true
        }
    }
}
