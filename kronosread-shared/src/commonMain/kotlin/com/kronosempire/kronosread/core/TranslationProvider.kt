package com.kronosempire.kronosread.core

/**
 * Platform-neutral contract for on-device translation engines.
 * Implementations must make model availability and network requirements explicit.
 */
interface TranslationProvider {
    val id: String
    suspend fun translate(
        text: String,
        sourceLanguage: String,
        targetLanguage: String,
    ): String
}
