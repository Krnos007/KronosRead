package com.kronosempire.kronosread

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubMarkupPreserverTest {
    @Test
    fun mapsTranslatedLinesToTheirOriginalParagraphs() {
        val document = Jsoup.parse(
            """<html xmlns="http://www.w3.org/1999/xhtml"><body>
                <p id="first">First <strong>important</strong> paragraph.</p>
                <p id="second">Second <a href="note.xhtml#n1">linked</a> paragraph.</p>
            </body></html>""",
            "",
            Parser.xmlParser()
        )

        EpubMarkupPreserver.applyTranslation(
            document.body(),
            "Primer párrafo importante.\nSegundo párrafo enlazado."
        )

        val paragraphs = document.select("body > p")
        assertEquals(2, paragraphs.size)
        assertTrue(paragraphs[0].text().contains("Primer"))
        assertTrue(paragraphs[1].text().contains("Segundo"))
        assertTrue(paragraphs[0].select("strong").isNotEmpty())
        assertEquals("note.xhtml#n1", paragraphs[1].selectFirst("a")?.attr("href"))
        assertEquals("first", paragraphs[0].id())
        assertEquals("second", paragraphs[1].id())
    }

    @Test
    fun fallsBackWithoutLosingStructureWhenLineCountsDiffer() {
        val document = Jsoup.parse(
            """<html><body><p id="one">One <em>two</em>.</p><p id="two">Three four.</p></body></html>""",
            "",
            Parser.xmlParser()
        )

        EpubMarkupPreserver.applyTranslation(document.body(), "Una frase traducida sin saltos.")

        assertEquals(2, document.select("p").size)
        assertTrue(document.select("em").isNotEmpty())
        assertEquals("one", document.select("p").first()?.id())
        assertEquals("two", document.select("p").last()?.id())
    }
}
