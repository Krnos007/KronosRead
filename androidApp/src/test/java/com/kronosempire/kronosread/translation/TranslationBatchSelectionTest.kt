package com.kronosempire.kronosread.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TranslationBatchSelectionTest {
    @Test
    fun selectsCurrentChapterOnly() {
        assertEquals(listOf(4), TranslationBatchSelection.currentChapter(8, 4))
    }

    @Test
    fun selectsInclusiveUserRangeInReadingOrder() {
        assertEquals(listOf(9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24),
            TranslationBatchSelection.chapterRange(40, 10, 25))
    }

    @Test
    fun sortsSelectedChaptersInReadingOrder() {
        assertEquals(listOf(1, 3, 7), TranslationBatchSelection.selectedChapters(8, setOf(7, 1, 3)))
    }

    @Test
    fun returnsOnlyPendingChapters() {
        assertEquals(listOf(0, 2, 4), TranslationBatchSelection.pendingChapters(5, setOf(1, 3)))
    }

    @Test
    fun retriesOnlyFailedChapters() {
        assertEquals(listOf(2, 6), TranslationBatchSelection.failedChapters(8, setOf(6, 2)))
    }

    @Test
    fun rejectsInvalidRangesAndChapterIndexes() {
        assertThrows(IllegalArgumentException::class.java) {
            TranslationBatchSelection.chapterRange(10, 0, 5)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TranslationBatchSelection.selectedChapters(4, setOf(4))
        }
    }
}
