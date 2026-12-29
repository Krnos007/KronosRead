package com.kronosempire.kronosread.translation

/** User-selectable ways to scope translation without forcing a whole-book operation. */
internal object TranslationBatchSelection {
    fun currentChapter(totalChapters: Int, currentIndex: Int): List<Int> {
        require(totalChapters >= 0)
        require(currentIndex in 0 until totalChapters) { "El capítulo actual no existe." }
        return listOf(currentIndex)
    }

    /** The user-facing range is one-based and inclusive; returned indices are zero-based. */
    fun chapterRange(totalChapters: Int, firstChapter: Int, lastChapter: Int): List<Int> {
        require(totalChapters >= 0)
        require(firstChapter >= 1 && lastChapter >= firstChapter && lastChapter <= totalChapters) {
            "El intervalo de capítulos no es válido."
        }
        return (firstChapter - 1 until lastChapter).toList()
    }

    fun selectedChapters(totalChapters: Int, selectedIndices: Set<Int>): List<Int> {
        require(totalChapters >= 0)
        require(selectedIndices.all { it in 0 until totalChapters }) {
            "La selección contiene capítulos inexistentes."
        }
        return selectedIndices.sorted()
    }

    fun pendingChapters(totalChapters: Int, completedIndices: Set<Int>): List<Int> {
        require(totalChapters >= 0)
        require(completedIndices.all { it in 0 until totalChapters }) {
            "El historial contiene capítulos inexistentes."
        }
        return (0 until totalChapters).filterNot { it in completedIndices }
    }

    fun failedChapters(totalChapters: Int, failedIndices: Set<Int>): List<Int> =
        selectedChapters(totalChapters, failedIndices)
}
