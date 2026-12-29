package com.kronosempire.kronosread.translation

/** Persisted quota state for one provider/model pair. */
internal data class PersistedTranslationQuotaState(
    val snapshot: TranslationQuotaSnapshot = TranslationQuotaSnapshot(),
    /** Start of the provider's current daily quota window, supplied by its profile. */
    val dailyWindowStartMillis: Long,
)

internal interface TranslationQuotaStateStore {
    fun load(profileKey: String): PersistedTranslationQuotaState?
    fun save(profileKey: String, state: PersistedTranslationQuotaState)
}

/**
 * Stateful quota ledger layered over the pure evaluator.
 *
 * The caller supplies the provider's current daily-window start and next reset
 * instant. This avoids assuming that all providers reset at local midnight.
 */
internal class TranslationQuotaLedger(
    private val store: TranslationQuotaStateStore,
) {
    @Synchronized
    fun evaluate(
        profileKey: String,
        policy: TranslationQuotaPolicy,
        nowMillis: Long,
        currentDailyWindowStartMillis: Long,
        nextDailyResetAtMillis: Long?,
        estimatedInputTokens: Long = 0L,
    ): TranslationQuotaDecision {
        require(profileKey.isNotBlank())
        val persisted = store.load(profileKey)
        val sameWindow = persisted?.dailyWindowStartMillis == currentDailyWindowStartMillis
        val original = if (sameWindow) persisted!!.snapshot else TranslationQuotaSnapshot()
        val recent = original.copy(
            requestTimestampsMillis = original.requestTimestampsMillis
                .filter { it <= nowMillis && nowMillis - it < MINUTE_MILLIS },
            tokenUsage = original.tokenUsage
                .filter { it.timestampMillis <= nowMillis && nowMillis - it.timestampMillis < MINUTE_MILLIS },
        )
        if (!sameWindow || recent != original) {
            store.save(
                profileKey,
                PersistedTranslationQuotaState(recent, currentDailyWindowStartMillis),
            )
        }
        return TranslationQuotaEvaluator.evaluate(
            policy = policy,
            snapshot = recent,
            nowMillis = nowMillis,
            dailyResetAtMillis = nextDailyResetAtMillis,
            estimatedInputTokensForNextRequest = estimatedInputTokens,
        )
    }

    /** Call only after the provider accepted/dispatched a request. */
    @Synchronized
    fun recordRequest(
        profileKey: String,
        nowMillis: Long,
        inputTokens: Long,
        currentDailyWindowStartMillis: Long,
    ) {
        require(profileKey.isNotBlank())
        require(inputTokens >= 0L)
        val persisted = store.load(profileKey)
        val previous = if (persisted?.dailyWindowStartMillis == currentDailyWindowStartMillis) {
            persisted.snapshot
        } else {
            TranslationQuotaSnapshot()
        }
        val requestTimes = previous.requestTimestampsMillis
            .filter { it <= nowMillis && nowMillis - it < MINUTE_MILLIS } + nowMillis
        val tokenEvents = previous.tokenUsage
            .filter { it.timestampMillis <= nowMillis && nowMillis - it.timestampMillis < MINUTE_MILLIS } +
            TranslationTokenUsage(nowMillis, inputTokens)
        store.save(
            profileKey,
            PersistedTranslationQuotaState(
                snapshot = TranslationQuotaSnapshot(
                    requestTimestampsMillis = requestTimes,
                    tokenUsage = tokenEvents,
                    requestsToday = previous.requestsToday + 1,
                    lastRequestAtMillis = nowMillis,
                ),
                dailyWindowStartMillis = currentDailyWindowStartMillis,
            ),
        )
    }

    private companion object {
        const val MINUTE_MILLIS = 60_000L
    }
}
