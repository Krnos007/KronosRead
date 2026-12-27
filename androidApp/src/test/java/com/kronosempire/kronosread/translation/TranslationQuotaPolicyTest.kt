package com.kronosempire.kronosread.translation

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationQuotaPolicyTest {
    @Test
    fun allowsRequestBelowConfiguredMinuteAndDailyLimits() {
        val result = TranslationQuotaEvaluator.evaluate(
            TranslationQuotaPolicy(requestsPerMinute = 15, requestsPerDay = 500),
            TranslationQuotaSnapshot(requestTimestampsMillis = listOf(1_000L, 2_000L), requestsToday = 20),
            nowMillis = 3_000L,
        )
        assertEquals(TranslationQuotaDecision.Allowed, result)
    }

    @Test
    fun waitsUntilOldestRequestLeavesRollingMinuteWindow() {
        val result = TranslationQuotaEvaluator.evaluate(
            TranslationQuotaPolicy(requestsPerMinute = 2),
            TranslationQuotaSnapshot(requestTimestampsMillis = listOf(10_000L, 20_000L)),
            nowMillis = 30_000L,
        )
        assertEquals(TranslationQuotaDecision.Wait(40_000L), result)
    }

    @Test
    fun dailyLimitStopsQueueUntilConfiguredReset() {
        val result = TranslationQuotaEvaluator.evaluate(
            TranslationQuotaPolicy(requestsPerDay = 500),
            TranslationQuotaSnapshot(requestsToday = 500),
            nowMillis = 10_000L,
            dailyResetAtMillis = 86_400_000L,
        )
        assertEquals(TranslationQuotaDecision.DailyLimitReached(86_400_000L), result)
    }

    @Test
    fun waitsForInputTokensToLeaveTheRollingMinuteWindow() {
        val result = TranslationQuotaEvaluator.evaluate(
            TranslationQuotaPolicy(inputTokensPerMinute = 1_000L),
            TranslationQuotaSnapshot(tokenUsage = listOf(
                TranslationTokenUsage(10_000L, 700L),
                TranslationTokenUsage(20_000L, 200L),
            )),
            nowMillis = 30_000L,
            estimatedInputTokensForNextRequest = 200L,
        )
        assertEquals(TranslationQuotaDecision.Wait(40_000L), result)
    }

    @Test
    fun rejectsSingleRequestLargerThanTokenQuota() {
        val result = TranslationQuotaEvaluator.evaluate(
            TranslationQuotaPolicy(inputTokensPerMinute = 1_000L),
            TranslationQuotaSnapshot(),
            nowMillis = 30_000L,
            estimatedInputTokensForNextRequest = 1_001L,
        )
        assertEquals(TranslationQuotaDecision.RequestExceedsTokenLimit(1_001L, 1_000L), result)
    }

    @Test
    fun enforcesCustomMinimumInterval() {
        val result = TranslationQuotaEvaluator.evaluate(
            TranslationQuotaPolicy(minimumIntervalMillis = 4_000L),
            TranslationQuotaSnapshot(lastRequestAtMillis = 10_000L),
            nowMillis = 12_000L,
        )
        assertEquals(TranslationQuotaDecision.Wait(2_000L), result)
    }

    @Test
    fun usesLongestWaitWhenMinuteAndMinimumIntervalBothApply() {
        val result = TranslationQuotaEvaluator.evaluate(
            TranslationQuotaPolicy(requestsPerMinute = 1, minimumIntervalMillis = 10_000L),
            TranslationQuotaSnapshot(requestTimestampsMillis = listOf(10_000L), lastRequestAtMillis = 10_000L),
            nowMillis = 20_000L,
        )
        assertEquals(TranslationQuotaDecision.Wait(50_000L), result)
    }
}
