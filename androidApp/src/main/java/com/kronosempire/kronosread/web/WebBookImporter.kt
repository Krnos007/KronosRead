package com.kronosempire.kronosread.web

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class WebChapter(val title: String, val sourceUrl: String, val text: String)

internal fun extractChapterText(document: org.jsoup.nodes.Document, selector: String, selectorMode: String): String {
    val query = selector.trim().ifBlank { if (selectorMode.equals("XPath", true)) "//article" else "article" }
    val nodes = when (selectorMode.uppercase()) {
        "CSS" -> {
            val selected = document.select(query)
            if (selected.isEmpty() && query == "article") document.select("main, body").take(1) else selected
        }
        "XPATH" -> document.selectXpath(query)
        else -> throw IllegalArgumentException("Modo de selector no válido: $selectorMode")
    }
    require(nodes.isNotEmpty()) { "El selector $selectorMode «$query» no encontró contenido." }
    return nodes.joinToString("\n\n") { it.text() }
        .replace(Regex("[\\t ]+"), " ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

internal class WebBookImporter {
    suspend fun discoverChapterUrls(
        siteUrl: String,
        firstChapterUrl: String,
        maxChapters: Int = 100,
        onProgress: (String) -> Unit = {},
    ): List<String> = withContext(Dispatchers.IO) {
        val site = java.net.URI(siteUrl.trim())
        val first = java.net.URI(firstChapterUrl.trim())
        require(site.scheme.equals("https", true) && first.scheme.equals("https", true)) {
            "La web y el primer capítulo deben usar HTTPS."
        }
        require(!site.host.isNullOrBlank() && site.host.equals(first.host, true)) {
            "El primer capítulo debe pertenecer al mismo sitio web."
        }
        require(maxChapters in 1..200) { "El límite debe estar entre 1 y 200 capítulos." }

        val found = linkedSetOf<String>()
        var current = firstChapterUrl.trim()
        while (found.size < maxChapters && found.add(current)) {
            onProgress("Analizando capítulo ${found.size}…")
            val page = Jsoup.connect(current)
                .userAgent("KronosRead/0.8.0 (Android reader)")
                .timeout(20_000)
                .maxBodySize(5 * 1024 * 1024)
                .followRedirects(false)
                .get()
            val links = page.select("a[href]")
            val next = links.firstOrNull { link ->
                val rel = link.attr("rel").lowercase().split(Regex("\\s+"))
                rel.contains("next") && !rel.contains("prev")
            } ?: links.firstOrNull { link ->
                val label = (link.text() + " " + link.attr("aria-label") + " " + link.attr("title")).lowercase()
                Regex("^(next|siguiente|cap[ií]tulo siguiente|chapter next|›|»|→)$").containsMatchIn(label.trim()) ||
                    Regex("(next chapter|siguiente cap[ií]tulo)").containsMatchIn(label)
            } ?: break

            val candidate = runCatching { java.net.URI(current).resolve(next.attr("href")).normalize() }.getOrNull() ?: break
            val candidateUrl = candidate.toString().substringBefore("#")
            if (!candidate.scheme.equals("https", true) ||
                !candidate.host.equals(site.host, true) ||
                candidateUrl in found
            ) break
            current = candidateUrl
        }
        require(found.isNotEmpty()) { "No se pudo detectar el primer capítulo." }
        found.toList()
    }

    suspend fun downloadFromStart(
        title: String,
        siteUrl: String,
        firstChapterUrl: String,
        cssSelector: String,
        destination: File,
        onProgress: (String) -> Unit,
    ): File {
        val urls = discoverChapterUrls(siteUrl, firstChapterUrl, onProgress = onProgress)
        return downloadAsEpub(title, urls, cssSelector, destination, onProgress)
    }

    suspend fun downloadAsEpub(
        title: String,
        rawUrls: List<String>,
        cssSelector: String,
        destination: File,
        onProgress: (String) -> Unit,
        selectorMode: String = "CSS",
    ): File = withContext(Dispatchers.IO) {
        val urls = rawUrls.map(String::trim).filter(String::isNotEmpty).distinct()
        require(urls.isNotEmpty()) { "Introduce al menos una dirección web." }
        require(urls.size <= 100) { "El lote admite un máximo de 100 capítulos por descarga." }
        val selector = cssSelector.trim().ifBlank { if (selectorMode.equals("XPath", true)) "//article" else "article" }
        val chapters = mutableListOf<WebChapter>()

        urls.forEachIndexed { index, url ->
            require(url.startsWith("https://", true)) {
                "Por seguridad, solo se permiten direcciones HTTPS: $url"
            }
            onProgress("Descargando ${index + 1}/${urls.size}: $url")
            val document = Jsoup.connect(url)
                .userAgent("KronosRead/0.7.0 (Android reader)")
                .timeout(20_000)
                .maxBodySize(5 * 1024 * 1024)
                .followRedirects(true)
                .get()

            val text = extractChapterText(document, selector, selectorMode)
                .replace(Regex("[\\t ]+"), " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            require(text.isNotBlank()) { "El selector $selectorMode «$selector» no encontró contenido en $url" }
            if (text.isNotBlank()) {
                chapters += WebChapter(document.title().ifBlank { "Capítulo ${index + 1}" }, url, text)
            }
            if (index < urls.lastIndex) delay(1200)
        }

        require(chapters.isNotEmpty()) { "No se encontró texto para crear el libro." }
        onProgress("Creando EPUB con ${chapters.size} capítulos…")
        destination.parentFile?.mkdirs()
        writeEpub(title.ifBlank { chapters.first().title }, chapters, destination)
        destination
    }

    private fun writeEpub(bookTitle: String, chapters: List<WebChapter>, destination: File) {
        val safeTitle = xml(bookTitle)
        val chapterFiles = chapters.mapIndexed { index, chapter ->
            val paragraphs = chapter.text.split(Regex("\\n+"))
                .filter(String::isNotBlank)
                .joinToString("\n") { "<p>${xml(it)}</p>" }
            val body = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
<head><title>${xml(chapter.title)}</title><meta charset="UTF-8"/></head>
<body><h1>${xml(chapter.title)}</h1>
<p class="source">Fuente: ${xml(chapter.sourceUrl)}</p>
$paragraphs
</body></html>"""
            "chapter${index + 1}.xhtml" to body
        }
        val manifest = chapterFiles.mapIndexed { index, pair ->
            """<item id="chapter${index + 1}" href="${pair.first}" media-type="application/xhtml+xml"/>"""
        }.joinToString("\n")
        val spine = chapters.indices.joinToString("\n") { """<itemref idref="chapter${it + 1}"/>""" }
        val nav = chapters.mapIndexed { index, chapter ->
            """<li><a href="chapter${index + 1}.xhtml">${xml(chapter.title)}</a></li>"""
        }.joinToString("\n")
        val container = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
</container>"""
        val opf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="book-id" xml:lang="es">
<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
<dc:identifier id="book-id">urn:uuid:${UUID.randomUUID()}</dc:identifier>
<dc:title>$safeTitle</dc:title><dc:language>es</dc:language>
</metadata>
<manifest>
<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
$manifest
</manifest>
<spine>$spine</spine>
</package>"""
        val navXhtml = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
<head><title>Índice</title></head><body><nav epub:type="toc"><h1>Índice</h1><ol>$nav</ol></nav></body></html>"""

        ZipOutputStream(FileOutputStream(destination)).use { zip ->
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
            zip.putText("META-INF/container.xml", container)
            zip.putText("OEBPS/content.opf", opf)
            zip.putText("OEBPS/nav.xhtml", navXhtml)
            chapterFiles.forEach { (name, html) -> zip.putText("OEBPS/$name", html) }
        }
    }

    private fun ZipOutputStream.putText(path: String, content: String) {
        putNextEntry(ZipEntry(path))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun xml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
