package com.kronosempire.kronosread.speech

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Android system TTS adapter. It uses voices installed on the device;
 * this class does not download or bundle voice data.
 */
internal class AndroidSpeechController(
    context: Context,
    private val onReady: (Boolean) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onProgress: (Int) -> Unit,
    private val onHighlight: (IntRange?) -> Unit,
    private val reportError: (String) -> Unit,
) {
    private data class ChunkInfo(val generation: Int, val start: Int, val length: Int)

    private val utterances = ConcurrentHashMap<String, ChunkInfo>()
    private var engine: TextToSpeech? = null
    private var initialized = false
    private var generation = 0
    private var fullText = ""
    private var languageTag = "es"
    private var currentPosition = 0
    private var chunkCount = 0
    private var completedChunks = 0

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            initialized = status == TextToSpeech.SUCCESS
            if (initialized) {
                engine?.setSpeechRate(1.0f)
                engine?.setPitch(1.0f)
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSpeakingChanged(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        val info = utterances.remove(utteranceId) ?: return
                        if (info.generation != generation) return
                        currentPosition = maxOf(currentPosition, info.start + info.length)
                        onProgress(currentPosition)
                        completedChunks++
                        if (completedChunks >= chunkCount) {
                            onHighlight(null)
                            onSpeakingChanged(false)
                        }
                    }

                    @Deprecated("Deprecated by Android")
                    override fun onError(utteranceId: String?) {
                        utterances.remove(utteranceId)
                        onSpeakingChanged(false)
                        reportError("El motor de voz no pudo leer este fragmento.")
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        utterances.remove(utteranceId)
                        onSpeakingChanged(false)
                        reportError("Error del motor de voz (código $errorCode).")
                    }

                    override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                        val info = utterances[utteranceId] ?: return
                        if (info.generation != generation) return
                        currentPosition = maxOf(currentPosition, info.start + end)
                        onProgress(currentPosition)
                        val absoluteStart = (info.start + start).coerceIn(0, fullText.length)
                        val absoluteEnd = (info.start + end).coerceIn(absoluteStart, fullText.length)
                        onHighlight(absoluteStart until absoluteEnd)
                    }
                })
            }
            onReady(initialized)
            if (!initialized) reportError("No se pudo iniciar el motor de texto a voz de Android.")
        }
    }

    fun setRate(rate: Float) {
        engine?.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
    }

    fun setPitch(pitch: Float) {
        engine?.setPitch(pitch.coerceIn(0.7f, 1.5f))
    }

    fun speak(text: String, language: String) {
        if (!initialized) {
            reportError("El motor de voz todavía no está preparado.")
            return
        }
        if (text.isBlank()) {
            reportError("No hay texto para leer en voz alta.")
            return
        }
        fullText = text
        languageTag = language.ifBlank { "es" }
        currentPosition = 0
        onHighlight(null)
        startFrom(0)
    }

    fun pause() {
        if (engine == null) return
        generation++
        engine?.stop()
        utterances.clear()
        onSpeakingChanged(false)
    }

    fun resume() {
        if (fullText.isNotBlank() && currentPosition < fullText.length) startFrom(currentPosition)
    }

    fun stop() {
        generation++
        engine?.stop()
        utterances.clear()
        fullText = ""
        currentPosition = 0
        onProgress(0)
        onHighlight(null)
        onSpeakingChanged(false)
    }

    fun close() {
        generation++
        engine?.stop()
        engine?.shutdown()
        engine = null
        initialized = false
    }

    private fun startFrom(offset: Int) {
        val tts = engine ?: return
        val locale = Locale.forLanguageTag(languageTag)
        val languageResult = tts.setLanguage(locale)
        if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            reportError("El dispositivo no tiene una voz instalada para «$languageTag». Instala los datos de voz desde los ajustes de texto a voz de Android.")
            return
        }

        generation++
        val activeGeneration = generation
        utterances.clear()
        onHighlight(null)
        val chunks = splitText(fullText, offset)
        chunkCount = chunks.size
        completedChunks = 0
        if (chunks.isEmpty()) {
            onSpeakingChanged(false)
            return
        }
        chunks.forEachIndexed { index, chunk ->
            val id = "kronos-$activeGeneration-$index"
            utterances[id] = ChunkInfo(activeGeneration, chunk.first, chunk.second.length)
            val params = Bundle()
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = tts.speak(chunk.second, queueMode, params, id)
            if (result == TextToSpeech.ERROR) {
                utterances.remove(id)
                reportError("El motor de voz rechazó el texto. Comprueba que haya una voz instalada.")
                onSpeakingChanged(false)
                return
            }
        }
    }

    private fun splitText(text: String, offset: Int): List<Pair<Int, String>> {
        val result = mutableListOf<Pair<Int, String>>()
        var cursor = offset.coerceIn(0, text.length)
        while (cursor < text.length) {
            var end = minOf(cursor + 2800, text.length)
            if (end < text.length) {
                val boundary = text.lastIndexOfAny(charArrayOf('\n', '.', '!', '?', '。', '！', '？'), end)
                if (boundary > cursor + 1200) end = boundary + 1
            }
            result += cursor to text.substring(cursor, end)
            cursor = end
        }
        return result
    }
}
