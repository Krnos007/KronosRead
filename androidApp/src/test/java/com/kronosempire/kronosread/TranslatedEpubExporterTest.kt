package com.kronosempire.kronosread

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class TranslatedEpubExporterTest {
    @Test
    fun translatedExportKeepsXhtmlElementsAndTheirAttributes() {
        val source = File.createTempFile("kronos-source-", ".epub")
        val output = File.createTempFile("kronos-output-", ".epub")
        try {
            createSourceEpub(source)
            output.outputStream().use { stream ->
                TranslatedEpubExporter.export(
                    source = source,
                    output = stream,
                    translatedChapters = mapOf(
                        "OEBPS/chapter.xhtml" to "Hola mundo y amigo. Segundo párrafo traducido."
                    ),
                    targetLanguage = "es"
                )
            }

            ZipFile(output).use { epub ->
                val chapter = epub.getInputStream(epub.getEntry("OEBPS/chapter.xhtml"))
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                val document = Jsoup.parse(chapter, "", org.jsoup.parser.Parser.xmlParser())
                val body = document.body()

                assertTrue(body.text().contains("Hola"))
                assertEquals("next.xhtml#section-2", body.selectFirst("a")?.attr("href"))
                assertTrue(body.select("img[src=images/illustration.jpg]").isNotEmpty())
                assertTrue(body.select("strong").isNotEmpty())
                assertTrue(body.select("em").isNotEmpty())
                assertEquals("intro", body.selectFirst("p")?.id())
                assertTrue(body.select("figure img").isNotEmpty())

                val opf = epub.getInputStream(epub.getEntry("OEBPS/package.opf"))
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                val packageDocument = Jsoup.parse(opf, "", org.jsoup.parser.Parser.xmlParser())
                assertEquals("es", packageDocument.getElementsByTag("dc:language").first()?.text())
            }
        } finally {
            source.delete()
            output.delete()
        }
    }

    private fun createSourceEpub(file: File) {
        ZipOutputStream(file.outputStream()).use { zip ->
            val mime = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            val crc = CRC32().apply { update(mime) }
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                compressedSize = mime.size.toLong()
                this.crc = crc.value
            })
            zip.write(mime)
            zip.closeEntry()

            add(zip, "META-INF/container.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles><rootfile full-path="OEBPS/package.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent())
            add(zip, "OEBPS/package.opf", """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0">
                  <metadata><dc:identifier>test-id</dc:identifier><dc:title>Test</dc:title><dc:language>en</dc:language></metadata>
                  <manifest><item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/></manifest>
                  <spine><itemref idref="chapter"/></spine>
                </package>
            """.trimIndent())
            add(zip, "OEBPS/chapter.xhtml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml">
                  <head><title>Chapter</title></head>
                  <body>
                    <h1 id="chapter-heading">Original heading</h1>
                    <p id="intro">Hello <strong>important</strong> world and <a href="next.xhtml#section-2">friend</a>.</p>
                    <figure id="illustration"><img src="images/illustration.jpg" alt="Illustration"/></figure>
                    <p id="ending">A <em>final</em> paragraph.</p>
                  </body>
                </html>
            """.trimIndent())
            add(zip, "OEBPS/images/illustration.jpg", byteArrayOf(1, 2, 3))
            add(zip, "OEBPS/next.xhtml", "<html><body><p id=\"section-2\">Next</p></body></html>")
        }
    }

    private fun add(zip: ZipOutputStream, name: String, content: String) =
        add(zip, name, content.toByteArray(Charsets.UTF_8))

    private fun add(zip: ZipOutputStream, name: String, content: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content)
        zip.closeEntry()
    }
}
