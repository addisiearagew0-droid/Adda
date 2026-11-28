package com.example.nlp

import com.example.model.ContactCandidate
import kotlin.math.max

class AmharicFuzzyContactMatcher {

    data class ScoredCandidate(
        val candidate: ContactCandidate,
        val score: Double
    )

    fun rankAndFilter(
        query: String,
        candidates: List<ContactCandidate>,
        minScoreThreshold: Double = 0.55,
        limit: Int = 5
    ): List<ContactCandidate> {
        val normalizedQuery = normalizeText(query)
        if (normalizedQuery.isBlank() || candidates.isEmpty()) return emptyList()

        val queryTokens = normalizedQuery.split(" ").filter { it.isNotBlank() }

        val scored = candidates.mapNotNull { candidate ->
            val normalizedName = normalizeText(candidate.displayName)
            if (normalizedName.isBlank()) return@mapNotNull null

            val nameTokens = normalizedName.split(" ").filter { it.isNotBlank() }
            val score = computeMatchScore(
                query = normalizedQuery,
                queryTokens = queryTokens,
                target = normalizedName,
                targetTokens = nameTokens
            )

            if (score >= minScoreThreshold) {
                ScoredCandidate(candidate = candidate, score = score)
            } else {
                null
            }
        }

        return scored
            .sortedByDescending { it.score }
            .distinctBy { it.candidate.phoneNumber }
            .take(limit)
            .map { it.candidate }
    }

    private fun computeMatchScore(
        query: String,
        queryTokens: List<String>,
        target: String,
        targetTokens: List<String>
    ): Double {
        if (target == query) return 1.0
        if (target.startsWith(query) || query.startsWith(target)) return 0.92
        if (target.contains(query)) return 0.85

        var bestTokenScore = 0.0
        for (qToken in queryTokens) {
            for (tToken in targetTokens) {
                val tokenSim = when {
                    tToken == qToken -> 0.90
                    tToken.startsWith(qToken) || qToken.startsWith(tToken) -> 0.80
                    tToken.contains(qToken) -> 0.75
                    else -> similarityRatio(qToken, tToken) * 0.82
                }
                if (tokenSim > bestTokenScore) {
                    bestTokenScore = tokenSim
                }
            }
        }

        val fullSim = similarityRatio(query, target)

        val matchedTokenCount = queryTokens.count { qToken ->
            targetTokens.any { tToken ->
                tToken == qToken || tToken.startsWith(qToken) || similarityRatio(qToken, tToken) >= 0.72
            }
        }
        val coverageBoost = if (queryTokens.isNotEmpty()) {
            (matchedTokenCount.toDouble() / queryTokens.size) * 0.15
        } else {
            0.0
        }

        return (max(bestTokenScore, fullSim) + coverageBoost).coerceAtMost(0.99)
    }

    fun normalizeText(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input.lowercase().trim()) {
            val mapped = when (ch) {
                'ሐ', 'ኀ' -> 'ሀ'
                'ሑ', 'ኁ' -> 'ሁ'
                'ሒ', 'ኂ' -> 'ሂ'
                'ሓ', 'ኃ' -> 'ሃ'
                'ሔ', 'ኄ' -> 'ሄ'
                'ሕ', 'ኅ' -> 'ህ'
                'ሖ', 'ኆ' -> 'ሆ'

                'ሠ' -> 'ሰ'
                'ሡ' -> 'ሱ'
                'ሢ' -> 'ሲ'
                'ሣ' -> 'ሳ'
                'ሤ' -> 'ሴ'
                'ሥ' -> 'ስ'
                'ሦ' -> 'ሶ'

                'ዐ' -> 'አ'
                'ዑ' -> 'ኡ'
                'ዒ' -> 'ኢ'
                'ዓ' -> 'ኣ'
                'ዔ' -> 'ኤ'
                'ዕ' -> 'እ'
                'ዖ' -> 'ኦ'

                'ፀ' -> 'ጸ'
                'ፁ' -> 'ጹ'
                'ፂ' -> 'ጺ'
                'ፃ' -> 'ጻ'
                'ፄ' -> 'ጼ'
                'ፅ' -> 'ጽ'
                'ጾ' -> 'ጾ'

                else -> if (ch.isLetterOrDigit() || ch.isWhitespace()) ch else ' '
            }
            sb.append(mapped)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun similarityRatio(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val distance = levenshteinDistance(a, b)
        return (maxLen - distance).toDouble() / maxLen
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j

        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost
                )
            }
        }
        return dp[a.length][b.length]
    }
}
