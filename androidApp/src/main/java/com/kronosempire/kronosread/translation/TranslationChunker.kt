package com.kronosempire.kronosread.translation

/**
 * Splits long text for ML Kit without dropping or inventing whitespace.
 * Boundaries prefer paragraphs, then sentence endings, then word boundaries.
 */
internal object TranslationChunker {
    fun split(text: String, maxChars: Int): List<String> {
        require(maxChars > 0) { "El tamaño del bloque debe ser positivo." }
        if (text.isEmpty()) return emptyList()
        if (text.length <= maxChars) return listOf(text)

        val chunks = ArrayList<String>()
        var start = 0
        while (start < text.length) {
            val hardEnd = (start + maxChars).coerceAtMost(text.length)
            if (hardEnd == text.length) {
                chunks += text.substring(start)
                break
            }

            val minimumUseful = start + maxChars / 2
            val newline = text.lastIndexOf('\n', hardEnd - 1)
                .takeIf { it >= minimumUseful }
            val sentence = findSentenceBoundary(text, start, hardEnd, minimumUseful)
            val whitespace = text.lastIndexOf(' ', hardEnd - 1)
                .takeIf { it >= minimumUseful }
            var split = when {
                newline != null -> newline + 1
                sentence != null -> sentence
                whitespace != null -> whitespace + 1
                else -> hardEnd
            }

            // Do not split a UTF-16 surrogate pair.
            if (split in 1 until text.length &&
                Character.isHighSurrogate(text[split - 1]) &&
                Character.isLowSurrogate(text[split])
            ) split--

            if (split <= start) split = hardEnd
            chunks += text.substring(start, split)
            start = split
        }
        return chunks
    }

    private fun findSentenceBoundary(
        text: String,
        start: Int,
        end: Int,
        minimumUseful: Int
    ): Int? {
        for (index in end - 2 downTo minimumUseful) {
            if (text[index] in ".!?" && text[index + 1].isWhitespace()) return index + 1
        }
        return null
    }
}
