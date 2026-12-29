package com.kronosempire.kronosread.translation

/**
 * Per-provider/model limits. Configure these from the provider's current quota dashboard;
 * Gemini limits are not universal and may vary by project, model and tier.
 */
internal data class TranslationQuotaPolicy(
    val requestsPerMinute: Int? = null,
    val inputTokensPerMinute: Long? = null,
    val requestsPerDay: Int? = null,
    val minimumIntervalMillis: Long = 0L,
) {
    init {
        require(requestsPerMinute == null || requestsPerMinute > 0)
        require(inputTokensPerMinute == null || inputTokensPerMinute > 0L)
        require(requestsPerDay == null || requestsPerDay > 0)
        require(minimumIntervalMillis >= 0L)
    }
}

internal data class TranslationTokenUsage(val timestampMillis: Long, val inputTokens: Long) {
    init { require(inputTokens >= 0L) }
}

internal data class TranslationQuotaSnapshot(
    /** Dispatch timestamps for this provider/model, retained for the rolling minute window. */
    val requestTimestampsMillis: List<Long> = emptyList(),
    val tokenUsage: List<TranslationTokenUsage> = emptyList(),
    /** Requests dispatched since the provider's configured daily reset. */
    val requestsToday: Int = 0,
    val lastRequestAtMillis: Long? = null,
)

internal sealed interface TranslationQuotaDecision {
    data object Allowed : TranslationQuotaDecision
    data class Wait(val millis: Long) : TranslationQuotaDecision
    data class DailyLimitReached(val resetAtMillis: Long?) : TranslationQuotaDecision
    data class RequestExceedsTokenLimit(val estimatedTokens: Long, val limit: Long) : TranslationQuotaDecision
}

/** Pure quota evaluator; persistence and provider-specific reset calendars stay outside. */
internal object TranslationQuotaEvaluator {
    private const val MINUTE_MILLIS = 60_000L

    fun evaluate(
        policy: TranslationQuotaPolicy,
        snapshot: TranslationQuotaSnapshot,
        nowMillis: Long,
        dailyResetAtMillis: Long? = null,
        estimatedInputTokensForNextRequest: Long = 0L,
    ): TranslationQuotaDecision {
        require(snapshot.requestsToday >= 0) { "El contador diario no puede ser negativo." }
        require(estimatedInputTokensForNextRequest >= 0L) { "La estimación de tokens no puede ser negativa." }
        if (policy.requestsPerDay != null && snapshot.requestsToday >= policy.requestsPerDay) {
            return TranslationQuotaDecision.DailyLimitReached(dailyResetAtMillis)
        }

        val waits = mutableListOf<Long>()
        policy.requestsPerMinute?.let { rpm ->
            val recent = snapshot.requestTimestampsMillis
                .filter { it <= nowMillis && nowMillis - it < MINUTE_MILLIS }
                .sorted()
            if (recent.size >= rpm) {
                waits += (recent[recent.size - rpm] + MINUTE_MILLIS - nowMillis).coerceAtLeast(1L)
            }
        }

        policy.inputTokensPerMinute?.let { tokenLimit ->
            if (estimatedInputTokensForNextRequest > tokenLimit) {
                return TranslationQuotaDecision.RequestExceedsTokenLimit(
                    estimatedInputTokensForNextRequest, tokenLimit
                )
            }
            val recentUsage = snapshot.tokenUsage
                .filter { it.timestampMillis <= nowMillis && nowMillis - it.timestampMillis < MINUTE_MILLIS }
                .sortedBy { it.timestampMillis }
                .toMutableList()
            var usedTokens = recentUsage.sumOf { it.inputTokens }
            var index = 0
            while (usedTokens + estimatedInputTokensForNextRequest > tokenLimit && index < recentUsage.size) {
                usedTokens -= recentUsage[index].inputTokens
                waits += (recentUsage[index].timestampMillis + MINUTE_MILLIS - nowMillis).coerceAtLeast(1L)
                index++
            }
        }

        val interval = policy.minimumIntervalMillis
        val last = snapshot.lastRequestAtMillis
        if (interval > 0L && last != null) {
            val remaining = last + interval - nowMillis
            if (remaining > 0L) waits += remaining
        }
        val waitMillis = waits.maxOrNull() ?: 0L
        return if (waitMillis > 0L) TranslationQuotaDecision.Wait(waitMillis)
        else TranslationQuotaDecision.Allowed
    }
}
