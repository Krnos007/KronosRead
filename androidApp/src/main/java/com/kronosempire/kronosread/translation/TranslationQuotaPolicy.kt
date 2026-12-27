package com.kronosempire.kronosread.translation

/**
 * Per-provider/model request limits. Values are configured from the user's actual quota
 * dashboard; the app must not assume a universal Gemini free-tier allowance.
 */
internal data class TranslationQuotaPolicy(
    val requestsPerMinute: Int? = null,
    val requestsPerDay: Int? = null,
    val minimumIntervalMillis: Long = 0L,
) {
    init {
        require(requestsPerMinute == null || requestsPerMinute > 0)
        require(requestsPerDay == null || requestsPerDay > 0)
        require(minimumIntervalMillis >= 0L)
    }
}

internal data class TranslationQuotaSnapshot(
    /** Dispatch timestamps for this provider/model, retained for the rolling minute window. */
    val requestTimestampsMillis: List<Long> = emptyList(),
    /** Requests dispatched since the provider's configured daily reset. */
    val requestsToday: Int = 0,
    val lastRequestAtMillis: Long? = null,
)

internal sealed interface TranslationQuotaDecision {
    data object Allowed : TranslationQuotaDecision
    data class Wait(val millis: Long) : TranslationQuotaDecision
    data class DailyLimitReached(val resetAtMillis: Long?) : TranslationQuotaDecision
}

/** Pure quota evaluator; persistence and provider-specific reset calendars stay outside. */
internal object TranslationQuotaEvaluator {
    private const val MINUTE_MILLIS = 60_000L

    fun evaluate(
        policy: TranslationQuotaPolicy,
        snapshot: TranslationQuotaSnapshot,
        nowMillis: Long,
        dailyResetAtMillis: Long? = null,
    ): TranslationQuotaDecision {
        require(snapshot.requestsToday >= 0) { "El contador diario no puede ser negativo." }
        if (policy.requestsPerDay != null && snapshot.requestsToday >= policy.requestsPerDay) {
            return TranslationQuotaDecision.DailyLimitReached(dailyResetAtMillis)
        }

        val waits = mutableListOf<Long>()
        val rpm = policy.requestsPerMinute
        if (rpm != null) {
            val recent = snapshot.requestTimestampsMillis
                .filter { it <= nowMillis && nowMillis - it < MINUTE_MILLIS }
                .sorted()
            if (recent.size >= rpm) {
                waits += (recent[recent.size - rpm] + MINUTE_MILLIS - nowMillis).coerceAtLeast(1L)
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
