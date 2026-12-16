package com.kronosempire.kronosread.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationChunkerTest {
    @Test
    fun preservesEveryCharacterAndWhitespace() {
        val source = ("Primera frase. Segunda frase con espacios.\n\n" +
            "Un párrafo nuevo con acentos y signos: ¡hola! ¿Qué tal? ").repeat(30)
        val chunks = TranslationChunker.split(source, 80)

        assertEquals(source, chunks.joinToString(separator = ""))
        assertTrue(chunks.all { it.length <= 80 })
    }

    @Test
    fun prefersParagraphBoundariesWhenAvailable() {
        val source = "A".repeat(45) + "\n\n" + "B".repeat(45)
        val chunks = TranslationChunker.split(source, 60)

        assertTrue(chunks.first().endsWith("\n"))
        assertEquals(source, chunks.joinToString(""))
    }

    @Test
    fun doesNotSplitSurrogatePairs() {
        val source = "a".repeat(9) + "😀" + "b".repeat(20)
        val chunks = TranslationChunker.split(source, 10)

        assertEquals(source, chunks.joinToString(""))
        chunks.zipWithNext().forEach { (left, right) ->
            assertTrue(left.isEmpty() || right.isEmpty() ||
                !Character.isHighSurrogate(left.last()) ||
                !Character.isLowSurrogate(right.first()))
        }
    }

    @Test
    fun handlesEmptyAndShortInputs() {
        assertTrue(TranslationChunker.split("", 10).isEmpty())
        assertEquals(listOf("corto"), TranslationChunker.split("corto", 10))
    }
}
