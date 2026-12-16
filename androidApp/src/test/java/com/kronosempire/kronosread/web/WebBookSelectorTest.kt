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
}
