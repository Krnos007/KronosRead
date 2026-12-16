package com.kronosempire.kronosread.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextualFilterEngineTest {
    @Test
    fun removeActionDeletesOnlyMatchingFragmentAndKeepsOriginal() {
        val input = "Story begins.\n\n[Advertisement]\n\nStory continues."
        val preview = ContextualFilterEngine.preview(
            input,
            listOf(ContextualFilterRule("ad", "Ads", "Promoción", "\\[Advertisement\\]", FilterAction.REMOVE))
        )

        assertEquals("Story begins.\n\n\n\nStory continues.", preview.filteredText)
        assertEquals(input, preview.originalText)
        assertEquals(1, preview.totalMatches)
    }

    @Test
    fun replaceActionUsesConfiguredReplacement() {
        val preview = ContextualFilterEngine.preview(
            "Name: Alice",
            listOf(ContextualFilterRule("name", "Anonimizar", "Privacidad", "Alice", FilterAction.REPLACE, "Unknown"))
        )
        assertEquals("Name: Unknown", preview.filteredText)
    }

    @Test
    fun foldActionKeepsOriginalFragmentInExpandableMetadata() {
        val preview = ContextualFilterEngine.preview(
            "Before spoiler After",
            listOf(ContextualFilterRule("spoiler", "Ocultar spoiler", "Spoiler", "spoiler", FilterAction.FOLD))
        )
        assertEquals("Before " + preview.foldedFragments.single().marker + " After", preview.filteredText)
        assertEquals("spoiler", preview.foldedFragments.single().originalText)
        assertEquals("Spoiler", preview.foldedFragments.single().category)
        assertEquals("Before spoiler After", preview.originalText)
    }

    @Test
    fun multipleFoldMatchesReceiveIndependentStableMarkers() {
        val preview = ContextualFilterEngine.preview(
            "spoiler one and spoiler two",
            listOf(ContextualFilterRule("spoiler", "Ocultar", "Spoiler", "spoiler", FilterAction.FOLD))
        )
        assertEquals(2, preview.foldedFragments.size)
        assertEquals(listOf("spoiler", "spoiler"), preview.foldedFragments.map { it.originalText })
        assertTrue(preview.foldedFragments[0].marker != preview.foldedFragments[1].marker)
        assertEquals(2, preview.totalMatches)
    }

    @Test
    fun dimActionKeepsMatchedTextAndMarksItForMutedRendering() {
        val preview = ContextualFilterEngine.preview(
            "Keep this note visible but muted.",
            listOf(ContextualFilterRule("note", "Atenuar nota", "Nota", "note", FilterAction.DIM))
        )
        val fragment = preview.foldedFragments.single()
        assertEquals("Keep this " + fragment.marker + " visible but muted.", preview.filteredText)
        assertEquals("note", fragment.originalText)
        assertTrue(fragment.dimmed)
        assertEquals("Keep this note visible but muted.", preview.originalText)
    }

    @Test
    fun disabledRulesDoNotChangeText() {
        val preview = ContextualFilterEngine.preview(
            "Keep this promotion line",
            listOf(ContextualFilterRule("promo", "Promoción", "Promoción", "promotion", FilterAction.REMOVE, enabled = false))
        )
        assertEquals("Keep this promotion line", preview.filteredText)
        assertEquals(0, preview.totalMatches)
    }

    @Test
    fun malformedRegexIsReportedInsteadOfSilentlyChangingText() {
        val error = runCatching {
            ContextualFilterEngine.preview(
                "Some text",
                listOf(ContextualFilterRule("bad", "Bad rule", "Test", "[", FilterAction.REMOVE))
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
    @Test
    fun rulesForBookIncludesGlobalAndMatchingBookRulesOnly() {
        val rules = listOf(
            ContextualFilterRule("global", "Global", "General", "ad", FilterAction.REMOVE),
            ContextualFilterRule("book-a", "Book A", "Spoiler", "spoiler", FilterAction.FOLD, scopeBookId = "a"),
            ContextualFilterRule("book-b", "Book B", "Promo", "promo", FilterAction.REMOVE, scopeBookId = "b")
        )

        assertEquals(listOf("global", "book-a"), ContextualFilterEngine.rulesForBook(rules, "a").map { it.id })
    }

}
