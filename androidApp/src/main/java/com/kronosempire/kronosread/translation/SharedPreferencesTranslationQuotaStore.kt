package com.kronosempire.kronosread.translation

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

/** SharedPreferences adapter; values stay in the app's private storage. */
internal class SharedPreferencesTranslationQuotaStore(
    context: Context,
) : TranslationQuotaStateStore {
    private val preferences: SharedPreferences =
        context.getSharedPreferences("kronosread_translation_quotas", Context.MODE_PRIVATE)

    override fun load(profileKey: String): PersistedTranslationQuotaState? {
        val prefix = keyPrefix(profileKey)
        if (!preferences.contains("$prefix.window")) return null
        val requests = preferences.getString("$prefix.requests", "").orEmpty()
            .split(',')
            .mapNotNull { it.toLongOrNull() }
        val tokens = preferences.getString("$prefix.tokens", "").orEmpty()
            .split(',')
            .mapNotNull { encoded ->
                val parts = encoded.split(':', limit = 2)
                if (parts.size != 2) null
                else {
                    val timestamp = parts[0].toLongOrNull()
                    val count = parts[1].toLongOrNull()
                    if (timestamp == null || count == null || count < 0L) null
                    else TranslationTokenUsage(timestamp, count)
                }
            }
        val lastRequest = preferences.getLong("$prefix.last", -1L).takeIf { it >= 0L }
        return PersistedTranslationQuotaState(
            snapshot = TranslationQuotaSnapshot(
                requestTimestampsMillis = requests,
                tokenUsage = tokens,
                requestsToday = preferences.getInt("$prefix.today", 0).coerceAtLeast(0),
                lastRequestAtMillis = lastRequest,
            ),
            dailyWindowStartMillis = preferences.getLong("$prefix.window", 0L),
        )
    }

    override fun save(profileKey: String, state: PersistedTranslationQuotaState) {
        val prefix = keyPrefix(profileKey)
        preferences.edit()
            .putString("$prefix.requests", state.snapshot.requestTimestampsMillis.joinToString(","))
            .putString(
                "$prefix.tokens",
                state.snapshot.tokenUsage.joinToString(",") { "${it.timestampMillis}:${it.inputTokens}" },
            )
            .putInt("$prefix.today", state.snapshot.requestsToday.coerceAtLeast(0))
            .putLong("$prefix.last", state.snapshot.lastRequestAtMillis ?: -1L)
            .putLong("$prefix.window", state.dailyWindowStartMillis)
            .apply()
    }

    private fun keyPrefix(profileKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(profileKey.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "profile_$digest"
    }
}
