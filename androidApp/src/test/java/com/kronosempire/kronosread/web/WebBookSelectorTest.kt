package com.kronosempire.kronosread.web

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WebBookSelectorTest {
    private val html = """
        <html><body>
          <main id="content">
            <article class="chapter"><h1>Capítulo uno</h1><p>Texto principal.</p></article>
            <aside>Publicidad que no debe extraerse.</aside>
          </main>
        </body></html>
    """.trimIndent()

    @Test
    fun extractsOnlyCssSelectedContent() {
        val text = extractChapterText(Jsoup.parse(html), "article.chapter", "CSS")
        assertEquals("Capítulo uno Texto principal.", text)
    }

    @Test
    fun extractsOnlyXpathSelectedContent() {
        val text = extractChapterText(Jsoup.parse(html), "//article[@class='chapter']", "XPath")
        assertEquals("Capítulo uno Texto principal.", text)
    }

    @Test
    fun rejectsUnknownSelectorMode() {
        assertThrows(IllegalArgumentException::class.java) {
            extractChapterText(Jsoup.parse(html), "article", "REGEX")
        }
    }

    @Test
    fun rejectsSelectorsThatMatchNothing() {
        assertThrows(IllegalArgumentException::class.java) {
            extractChapterText(Jsoup.parse(html), "//section[@id='missing']", "XPath")
        }
    }
    @Test
    fun removesConfiguredElementsBeforeExtraction() {
        val dirty = """<html><body><article><p>Historia real.</p><div class="promo">Compra ahora</div></article></body></html>"""
        val text = extractChapterText(Jsoup.parse(dirty), "article", "CSS", listOf(".promo"))
        assertEquals("Historia real.", text)
    }

    @Test
    fun autoDetectsMainContentWhenDefaultArticleIsMissing() {
        val page = Jsoup.parse("""
            <html><body><nav><a>Inicio</a></nav><main class="entry-content">
            <h1>La historia</h1>
            <p>Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. Texto narrativo de la novela. </p>
            <p>Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. Otro párrafo de la historia. </p>
            </main></body></html>
        """.trimIndent())
        val text = extractChapterText(page, "article", "CSS")
        assertEquals(true, text.contains("Texto narrativo"))
        assertEquals(false, text.contains("Inicio"))
    }

    @Test
    fun selectedChaptersKeepTheirOriginalReadingOrder() {
        val discovered = listOf("chapter-1", "chapter-2", "chapter-3", "chapter-4")
        val selected = setOf("chapter-4", "chapter-2")
        assertEquals(listOf("chapter-2", "chapter-4"), orderedSelectedChapterUrls(discovered, selected))
    }

    @Test
    fun emptyChapterSelectionProducesNoDownloads() {
        assertEquals(emptyList<String>(), orderedSelectedChapterUrls(listOf("one", "two"), emptySet()))
    }

    @Test
    fun retryDelayUsesBoundedExponentialBackoff() {
        assertEquals(1_000L, webRetryDelayMillis(1))
        assertEquals(2_000L, webRetryDelayMillis(2))
        assertEquals(4_000L, webRetryDelayMillis(3))
        assertEquals(8_000L, webRetryDelayMillis(4))
        assertEquals(8_000L, webRetryDelayMillis(8))
    }

    @Test
    fun retryDelayRejectsInvalidAttemptNumber() {
        assertThrows(IllegalArgumentException::class.java) { webRetryDelayMillis(0) }
    }

    @Test
    fun extractsChapterTitleWithConfiguredCssSelector() {
        val page = Jsoup.parse("<html><head><title>Nombre genérico</title></head><body><h2 class='chapter-title'>Capítulo especial</h2></body></html>")
        assertEquals("Capítulo especial", extractChapterTitle(page, ".chapter-title"))
    }

}
