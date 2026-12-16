package com.kronosempire.kronosread.translation

import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.kronosempire.kronosread.core.TranslationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Google ML Kit on-device translation.
 * The first use may require downloading language models; later translations work offline.
 */
class MlKitTranslationProvider : TranslationProvider {
    override val id: String = "mlkit-on-device"

    override suspend fun translate(
        text: String,
        sourceLanguage: String,
        targetLanguage: String,
    ): String = withContext(Dispatchers.IO) {
        require(text.isNotBlank()) { "No hay texto para traducir." }
        val source = TranslateLanguage.fromLanguageTag(sourceLanguage.trim())
            ?: error("Idioma de origen no compatible: $sourceLanguage")
        val target = TranslateLanguage.fromLanguageTag(targetLanguage.trim())
            ?: error("Idioma de destino no compatible: $targetLanguage")
        if (source == target) return@withContext text

        val translator = Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(source)
                .setTargetLanguage(target)
                .build()
        )
        try {
            Tasks.await(translator.downloadModelIfNeeded(DownloadConditions.Builder().build()))
            TranslationChunker.split(text, MAX_CHUNK_CHARS)
                .map { chunk -> Tasks.await(translator.translate(chunk)) }
                .joinToString(separator = "")
        } finally {
            translator.close()
        }
    }

    private companion object {
        const val MAX_CHUNK_CHARS = 3500
    }
}
