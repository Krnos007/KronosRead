package com.kronosempire.kronosread.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextProcessingEngineTest {
    @Test
    fun removesOnlyAdjacentDuplicateParagraphsAndKeepsDistinctStoryText() {
        val repeated = "This is a sufficiently long paragraph repeated by a faulty web page."
        val input = "$repeated\n\n$repeated\n\nThe same phrase appears again in another scene."
        val preview = TextProcessingEngine.previewCleanup(input)

        assertEquals(1, preview.removedDuplicates)
        assertTrue(preview.cleanedText.contains("The same phrase appears again"))
        assertEquals(2, preview.cleanedText.split("\\n\\n").size)
        assertEquals(input, preview.originalText)
    }

    @Test
    fun detectsSpanishPromotionsAndNavigationButKeepsDialogue() {
        val input = "—Síguenos para más capítulos.\n\nCapítulo anterior\n\n—No pienso abandonar a mis amigos."
        val preview = TextProcessingEngine.previewCleanup(input)

        assertEquals(1, preview.removedPromotions)
        assertEquals(1, preview.removedNavigation)
        assertTrue(preview.cleanedText.contains("—No pienso abandonar"))
    }

    @Test
    fun detectsChinesePlatformNoiseAndCanDisableCategories() {
        val input = "订阅\n\n主人公抬起头，望向远方。"
        val cleaned = TextProcessingEngine.previewCleanup(input)
        val untouched = TextProcessingEngine.previewCleanup(
            input,
            CleanupOptions(removePromotionalLines = false, removeNavigationLines = false, removeWatermarks = false)
        )

        assertTrue(cleaned.cleanedText.contains("主人公"))
        assertTrue(untouched.cleanedText.contains("订阅"))
    }

    @Test
    fun doesNotRemoveNonConsecutiveRepeatedMotifs() {
        val repeated = "The old bell rang three times across the silent valley."
        val input = "$repeated\n\nA different paragraph.\n\n$repeated"
        val preview = TextProcessingEngine.previewCleanup(input)

        assertEquals(0, preview.removedDuplicates)
        assertEquals(3, preview.cleanedText.split("\n\n").size)
    }
}
