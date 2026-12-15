package com.kronosempire.kronosread.translation

import android.content.Context
import com.kronosempire.kronosread.core.TranslationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Persistent, private app-storage cache around the on-device translation provider.
 * Cache keys include the full input and both language tags to avoid cross-book collisions.
 */
internal class CachedTranslationProvider(context: Context) : TranslationProvider {
    private val delegate = MlKitTranslationProvider()
    private val cacheDirectory = File(context.filesDir, "translations")

    override val id: String = "cached-mlkit-on-device"

    override suspend fun translate(
        text: String,
        sourceLanguage: String,
        targetLanguage: String,
    ): String = withContext(Dispatchers.IO) {
        require(text.isNotBlank()) { "No hay texto para traducir." }
        cacheDirectory.mkdirs()
        val keyInput = "$sourceLanguage\u0000$targetLanguage\u0000$text"
        val key = MessageDigest.getInstance("SHA-256")
            .digest(keyInput.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
        val cachedFile = File(cacheDirectory, "$key.txt")
        if (cachedFile.isFile) {
            runCatching { return@withContext cachedFile.readText(Charsets.UTF_8) }
        }

        val translated = delegate.translate(text, sourceLanguage, targetLanguage)
        val temporary = File(cacheDirectory, "$key.tmp")
        runCatching {
            temporary.writeText(translated, Charsets.UTF_8)
            if (!temporary.renameTo(cachedFile)) {
                cachedFile.writeText(translated, Charsets.UTF_8)
                temporary.delete()
            }
            pruneCache()
        }
        translated
    }

    private fun pruneCache() {
        val entries = cacheDirectory.listFiles()
            ?.filter { it.isFile && it.extension == "txt" }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        entries.drop(MAX_CACHE_ENTRIES).forEach { it.delete() }
    }

    private companion object {
        const val MAX_CACHE_ENTRIES = 80
    }
}
