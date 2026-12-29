package com.kronosempire.kronosread.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationQuotaLedgerTest {
    private class FakeStore : TranslationQuotaStateStore {
        private val states = mutableMapOf<String, PersistedTranslationQuotaState>()
        override fun load(profileKey: String) = states[profileKey]
        override fun save(profileKey: String, state: PersistedTranslationQuotaState) {
            states[profileKey] = state
        }
    }

    @Test
    fun dailyLimitPersistsAndResetsOnlyWhenProviderWindowChanges() {
        val store = FakeStore()
        val ledger = TranslationQuotaLedger(store)
        val policy = TranslationQuotaPolicy(requestsPerDay = 2)
        ledger.recordRequest("gemini::model-a", 10_000L, 100L, 0L)
        ledger.recordRequest("gemini::model-a", 11_000L, 100L, 0L)

        val blocked = ledger.evaluate(
            "gemini::model-a", policy, 12_000L,
            currentDailyWindowStartMillis = 0L,
            nextDailyResetAtMillis = 86_400_000L,
        )
        assertTrue(blocked is TranslationQuotaDecision.DailyLimitReached)

        val nextWindow = ledger.evaluate(
            "gemini::model-a", policy, 90_000_000L,
            currentDailyWindowStartMillis = 86_400_000L,
            nextDailyResetAtMillis = 172_800_000L,
        )
        assertEquals(TranslationQuotaDecision.Allowed, nextWindow)
    }

    @Test
    fun requestWindowSurvivesLedgerRecreation() {
        val store = FakeStore()
        TranslationQuotaLedger(store).recordRequest("provider::model", 30_000L, 50L, 0L)

        val restartedLedger = TranslationQuotaLedger(store)
        val decision = restartedLedger.evaluate(
            "provider::model",
            TranslationQuotaPolicy(requestsPerMinute = 1),
            nowMillis = 31_000L,
            currentDailyWindowStartMillis = 0L,
            nextDailyResetAtMillis = 86_400_000L,
        )
        assertTrue(decision is TranslationQuotaDecision.Wait)
        assertEquals(59_000L, (decision as TranslationQuotaDecision.Wait).millis)
    }

    @Test
    fun tokenWindowAndMinimumIntervalAreEnforced() {
        val store = FakeStore()
        val ledger = TranslationQuotaLedger(store)
        ledger.recordRequest("provider::model", 10_000L, 700L, 0L)

        val tokenLimited = ledger.evaluate(
            "provider::model",
            TranslationQuotaPolicy(inputTokensPerMinute = 1_000L),
            nowMillis = 11_000L,
            currentDailyWindowStartMillis = 0L,
            nextDailyResetAtMillis = null,
            estimatedInputTokens = 400L,
        )
        assertTrue(tokenLimited is TranslationQuotaDecision.Wait)

        val intervalLimited = ledger.evaluate(
            "provider::model",
            TranslationQuotaPolicy(minimumIntervalMillis = 5_000L),
            nowMillis = 12_000L,
            currentDailyWindowStartMillis = 0L,
            nextDailyResetAtMillis = null,
        )
        assertEquals(TranslationQuotaDecision.Wait(3_000L), intervalLimited)
    }

    @Test
    fun oldRequestEventsArePrunedBeforeEvaluation() {
        val store = FakeStore()
        val ledger = TranslationQuotaLedger(store)
        ledger.recordRequest("provider::model", 1_000L, 10L, 0L)

        val decision = ledger.evaluate(
            "provider::model",
            TranslationQuotaPolicy(requestsPerMinute = 1),
            nowMillis = 62_000L,
            currentDailyWindowStartMillis = 0L,
            nextDailyResetAtMillis = null,
        )
        assertEquals(TranslationQuotaDecision.Allowed, decision)
    }
}
