package com.coderGtm.yantra.search

import com.coderGtm.yantra.apps.AppBlock
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.max
import kotlin.math.min

data class ScoredApp(
    val app: AppBlock,
    val score: Double,
)

/**
 * Low-latency fuzzy matcher and regex-safe live suggestion filter.
 * Deterministic scoring: Exact > Prefix > Word-boundary/Acronym > Substring > Subsequence/Edit.
 */
object FuzzyMatcher {

    fun buildSafeSearchRegex(query: String): Regex {
        return Regex(Pattern.quote(query), RegexOption.IGNORE_CASE)
    }

    fun safeContainsFilter(query: String, candidate: String): Boolean {
        if (query.isEmpty()) return true
        return buildSafeSearchRegex(query).containsMatchIn(candidate)
    }

    fun rankApps(
        query: String,
        apps: List<AppBlock>,
        minScore: Double = 0.25,
    ): List<ScoredApp> {
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return emptyList()

        val matches = ArrayList<ScoredApp>(min(apps.size, 32))
        for (i in apps.indices) {
            val app = apps[i]
            val labelScore = findSimilarityNormalized(trimmed, app.normalizedLabel)
            if (labelScore >= minScore) {
                matches.add(ScoredApp(app, labelScore))
            }
        }

        matches.sortWith(
            compareByDescending<ScoredApp> { it.score }
                .thenBy { it.app.normalizedLabel.length }
                .thenBy { it.app.normalizedLabel },
        )
        return matches
    }

    fun findBestApp(query: String, apps: List<AppBlock>, minScore: Double = 0.25): AppBlock? {
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return null

        var bestApp: AppBlock? = null
        var bestScore = minScore - 1e-6

        for (i in apps.indices) {
            val app = apps[i]
            val score = findSimilarityNormalized(trimmed, app.normalizedLabel)
            if (score > bestScore) {
                bestScore = score
                bestApp = app
            }
        }
        return bestApp
    }

    fun findSimilarity(query: String, candidate: String): Double {
        val q = AppBlock.normalizeLabel(query)
        val c = AppBlock.normalizeLabel(candidate)
        return findSimilarityNormalized(q, c)
    }

    internal fun findSimilarityNormalized(q: String, c: String): Double {
        if (q.isEmpty() || c.isEmpty()) return 0.0
        if (q == c) return 1.0

        val qLen = q.length
        val cLen = c.length

        // 1. Direct prefix match ("spot" -> "spotify")
        if (c.startsWith(q)) {
            val lengthRatio = qLen.toDouble() / cLen.toDouble()
            return 0.90 + 0.09 * lengthRatio
        }

        // 2. Word-boundary prefix match ("maps" -> "google maps")
        var wordStart = 0
        var wordIndex = 0
        while (wordStart < cLen) {
            while (wordStart < cLen && !c[wordStart].isLetterOrDigit()) wordStart++
            if (wordStart >= cLen) break
            if (c.regionMatches(wordStart, q, 0, qLen, ignoreCase = false)) {
                val positionPenalty = min(wordIndex * 0.02, 0.08)
                return 0.87 - positionPenalty
            }
            while (wordStart < cLen && c[wordStart].isLetterOrDigit()) wordStart++
            wordIndex++
        }

        // 3. Acronym initials match ("gm" -> "google maps", "ytm" -> "youtube music")
        if (qLen in 2..6 && matchesInitials(q, c)) {
            return 0.80
        }

        // 4. Contiguous substring match
        val subIndex = c.indexOf(q)
        if (subIndex >= 0) {
            val tightness = qLen.toDouble() / cLen.toDouble()
            return 0.65 + 0.12 * tightness
        }

        // 5. Ordered subsequence match with gap penalty ("sptf" -> "spotify")
        val subseqScore = orderedSubsequenceScore(q, c)
        if (subseqScore > 0.0) {
            return subseqScore
        }

        // 6. Typo-tolerant bounded Levenshtein similarity (for short queries)
        if (qLen >= 3 && kotlin.math.abs(qLen - cLen) <= max(3, qLen)) {
            val dist = levenshteinDistance(q, c)
            val maxLen = max(qLen, cLen)
            val ratio = 1.0 - (dist.toDouble() / maxLen.toDouble())
            if (ratio >= 0.45) {
                return ratio * 0.55
            }
        }

        return 0.0
    }

    private fun matchesInitials(q: String, c: String): Boolean {
        var qIdx = 0
        var expectWordStart = true
        for (i in 0 until c.length) {
            val ch = c[i]
            if (!ch.isLetterOrDigit()) {
                expectWordStart = true
            } else if (expectWordStart) {
                if (ch == q[qIdx]) {
                    qIdx++
                    if (qIdx == q.length) return true
                }
                expectWordStart = false
            }
        }
        return false
    }

    private fun orderedSubsequenceScore(q: String, c: String): Double {
        var qIdx = 0
        var firstMatch = -1
        var lastMatch = -1
        for (i in 0 until c.length) {
            if (c[i] == q[qIdx]) {
                if (firstMatch < 0) firstMatch = i
                lastMatch = i
                qIdx++
                if (qIdx == q.length) break
            }
        }
        if (qIdx != q.length) return 0.0
        val span = (lastMatch - firstMatch + 1).coerceAtLeast(1)
        val density = q.length.toDouble() / span.toDouble()
        return 0.38 + 0.24 * density
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)

        for (i in 1..m) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..n) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }
}
