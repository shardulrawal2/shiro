package com.coderGtm.yantra.commands

import java.util.Locale
import kotlin.math.min

/**
 * Computes Damerau-Levenshtein edit distance + prefix matching to suggest up to 3 close
 * built-in commands or user aliases whenever the user enters an unknown command token.
 */
object CommandTypoMatcher {

    fun damerauLevenshteinDistance(a: String, b: String): Int {
        val s1 = a.lowercase(Locale.ROOT)
        val s2 = b.lowercase(Locale.ROOT)
        val n = s1.length
        val m = s2.length
        if (n == 0) return m
        if (m == 0) return n

        val d = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) d[i][0] = i
        for (j in 0..m) d[0][j] = j

        for (i in 1..n) {
            for (j in 1..m) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                var best = min(
                    min(d[i - 1][j] + 1, d[i][j - 1] + 1),
                    d[i - 1][j - 1] + cost,
                )
                if (i > 1 && j > 1 && s1[i - 1] == s2[j - 2] && s1[i - 2] == s2[j - 1]) {
                    best = min(best, d[i - 2][j - 2] + 1)
                }
                d[i][j] = best
            }
        }
        return d[n][m]
    }

    fun suggestCommands(
        unknownToken: String,
        builtInCommands: Collection<String>,
        aliases: Collection<String> = emptyList(),
        maxSuggestions: Int = 3,
    ): List<String> {
        val query = unknownToken.trim().lowercase(Locale.ROOT)
        if (query.isEmpty()) return emptyList()

        val candidates = (builtInCommands + aliases)
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() && it != query }
            .distinct()

        data class ScoredCandidate(
            val token: String,
            val distance: Int,
            val isPrefix: Boolean,
            val isSubsequence: Boolean,
        )

        val scored = candidates.mapNotNull { candidate ->
            val dist = damerauLevenshteinDistance(query, candidate)
            val prefix = query.length >= 2 && candidate.startsWith(query)
            val subseq = query.length >= 2 && isOrderedSubsequence(query, candidate)
            val allowedByDistance = dist <= 2
            val allowedByPrefix = prefix && (candidate.length - query.length) <= 5
            if (allowedByDistance || allowedByPrefix) {
                ScoredCandidate(candidate, dist, prefix, subseq)
            } else {
                null
            }
        }

        return scored.sortedWith(
            compareByDescending<ScoredCandidate> { it.isPrefix }
                .thenBy { it.distance }
                .thenByDescending { it.isSubsequence }
                .thenBy { it.token },
        )
            .take(maxSuggestions)
            .map { it.token }
    }

    private fun isOrderedSubsequence(query: String, candidate: String): Boolean {
        var qi = 0
        var ci = 0
        while (qi < query.length && ci < candidate.length) {
            if (query[qi] == candidate[ci]) qi++
            ci++
        }
        return qi == query.length
    }
}
