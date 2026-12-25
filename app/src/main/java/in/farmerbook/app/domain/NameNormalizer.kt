package `in`.farmerbook.app.domain

import java.util.Locale

/**
 * Name normalization and fuzzy similarity matching (never auto-merges).
 * Also provides Sheet text formula-injection safety checks.
 */
object NameNormalizer {

    private val whitespaceRegex = Regex("\\s+")
    private val formulaPrefixes = charArrayOf('=', '+', '-', '@', '\t', '\r')

    fun cleanDisplay(raw: String): String =
        raw.trim().replace(whitespaceRegex, " ")

    fun normalizeKey(raw: String): String =
        cleanDisplay(raw).lowercase(Locale.ROOT)

    fun isSameName(a: String, b: String): Boolean =
        normalizeKey(a) == normalizeKey(b)

    fun levenshteinDistance(a: String, b: String): Int {
        val s1 = normalizeKey(a)
        val s2 = normalizeKey(b)
        if (s1 == s2) return 0
        if (s1.isEmpty()) return s2.length
        if (s2.isEmpty()) return s1.length

        var prev = IntArray(s2.length + 1) { it }
        var curr = IntArray(s2.length + 1)

        for (i in s1.indices) {
            curr[0] = i + 1
            for (j in s2.indices) {
                val cost = if (s1[i] == s2[j]) 0 else 1
                curr[j + 1] = minOf(
                    curr[j] + 1,
                    prev[j + 1] + 1,
                    prev[j] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[s2.length]
    }

    /**
     * Returns close existing names (e.g. "Tamatar" when user types "Tamater")
     * so the UI can ask "Kya ye wahi hai?" without auto-merging.
     */
    fun findSimilarNames(
        candidate: String,
        existingNames: Collection<String>,
        maxDistance: Int = 2,
    ): List<String> {
        val candidateKey = normalizeKey(candidate)
        if (candidateKey.length < 3) return emptyList()

        return existingNames
            .asSequence()
            .map { cleanDisplay(it) }
            .distinctBy { normalizeKey(it) }
            .filter { normalizeKey(it) != candidateKey }
            .mapNotNull { existing ->
                val dist = levenshteinDistance(candidateKey, existing)
                val limit = if (candidateKey.length <= 4) 1 else maxDistance
                if (dist in 1..limit) existing to dist else null
            }
            .sortedBy { it.second }
            .map { it.first }
            .toList()
    }

    /**
     * True when text starts with a character that spreadsheets could interpret as a formula.
     * In Google Sheets API we always write user text with ExtendedValue.stringValue so
     * formulas are never evaluated; this helper guards CSV/plain exports as well.
     */
    fun startsWithFormulaChar(raw: String): Boolean {
        if (raw.isEmpty()) return false
        return formulaPrefixes.contains(raw[0])
    }

    /**
     * Prepares a literal string value safe for Google Sheets `stringValue` cells.
     * Preserves exact user text (like "=1+1") without modifying it; Sheets treats `stringValue`
     * strictly as text, never a formula.
     */
    fun asLiteralSheetText(raw: String): String = raw
}
