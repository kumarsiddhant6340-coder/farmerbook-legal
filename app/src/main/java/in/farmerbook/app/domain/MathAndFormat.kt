package `in`.farmerbook.app.domain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Pure Kotlin math, expression parsing, and Indian number/currency formatting helpers.
 * Zero Android dependencies so every rule is fast and deterministic in JVM tests.
 */
object MathAndFormat {

    const val MONEY_SCALE = 2
    val ROUNDING: RoundingMode = RoundingMode.HALF_UP
    val ZERO: BigDecimal = BigDecimal.ZERO.setScale(MONEY_SCALE, ROUNDING)

    fun bd(value: Int): BigDecimal = BigDecimal.valueOf(value.toLong())

    fun bd(value: Long): BigDecimal = BigDecimal.valueOf(value)

    fun bd(value: String): BigDecimal = BigDecimal(value.trim())

    fun roundMoney(value: BigDecimal): BigDecimal = value.setScale(MONEY_SCALE, ROUNDING)

    fun safeDivide(numerator: BigDecimal, denominator: BigDecimal): BigDecimal? {
        if (denominator.compareTo(BigDecimal.ZERO) <= 0) return null
        return numerator.divide(denominator, MONEY_SCALE, ROUNDING)
    }

    /**
     * Parses a number or addition expression such as "50+90" -> 140 or "1,200 + 300.5" -> 1500.5.
     * Returns null for blank or invalid inputs instead of throwing.
     */
    fun parseExpression(raw: String?): BigDecimal? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        if (cleaned.startsWith("+") || cleaned.endsWith("+") || cleaned.contains("++")) {
            return null
        }
        val parts = cleaned.split("+")
        var total = BigDecimal.ZERO
        for (part in parts) {
            if (part.isEmpty()) return null
            val number = part.toBigDecimalOrNull() ?: return null
            total = total.add(number)
        }
        return total.stripTrailingZeros().let {
            if (it.scale() < 0) it.setScale(0) else it
        }
    }

    /**
     * Formats an amount using Indian digit grouping (12,34,567) prefixed with "Rs ".
     */
    fun formatIndianRupees(amount: BigDecimal, showZeroDecimals: Boolean = false): String {
        val rounded = roundMoney(amount)
        val isNegative = rounded.compareTo(BigDecimal.ZERO) < 0
        val absValue = rounded.abs()
        val formattedNumber = formatIndianNumber(absValue, showZeroDecimals = showZeroDecimals)
        return if (isNegative) "-Rs $formattedNumber" else "Rs $formattedNumber"
    }

    /**
     * Formats a rate for display, returning "-" when unavailable (null).
     */
    fun formatRateOrDash(rate: BigDecimal?): String {
        if (rate == null) return "-"
        return formatIndianNumber(roundMoney(rate), showZeroDecimals = false)
    }

    /**
     * Formats numbers with Indian thousands/lakhs/crores grouping: 1234567 -> 12,34,567.
     */
    fun formatIndianNumber(value: BigDecimal, showZeroDecimals: Boolean = false): String {
        val isNegative = value.compareTo(BigDecimal.ZERO) < 0
        val scaled = roundMoney(value.abs())
        val plain = scaled.toPlainString()
        val parts = plain.split(".")
        val intPart = parts[0]
        val decPart = parts.getOrNull(1) ?: ""

        val groupedInt = groupIndianDigits(intPart)
        val result = when {
            showZeroDecimals -> "$groupedInt.${decPart.padEnd(MONEY_SCALE, '0')}"
            decPart.isEmpty() || decPart.all { it == '0' } -> groupedInt
            else -> "$groupedInt.${decPart.trimEnd('0')}"
        }
        return if (isNegative) "-$result" else result
    }

    private fun groupIndianDigits(digits: String): String {
        if (digits.length <= 3) return digits
        val lastThree = digits.takeLast(3)
        val remaining = digits.dropLast(3)
        val groups = mutableListOf<String>()
        var idx = remaining.length
        while (idx > 0) {
            val start = (idx - 2).coerceAtLeast(0)
            groups.add(remaining.substring(start, idx))
            idx = start
        }
        groups.reverse()
        return groups.joinToString(",") + "," + lastThree
    }
}
