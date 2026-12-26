package com.kronosempire.kronosread.web

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Exponential backoff for a failed web request; attempt numbers start at one. */
internal fun webRetryDelayMillis(failedAttempt: Int, baseMillis: Long = 1_000L, maxMillis: Long = 8_000L): Long {
    require(failedAttempt >= 1) { "El intento debe comenzar en uno." }
    require(baseMillis >= 0L && maxMillis >= 0L) { "Los intervalos no pueden ser negativos." }
    val multiplier = 1L shl (failedAttempt - 1).coerceAtMost(20)
    return (baseMillis * multiplier).coerceAtMost(maxMillis)
}

internal data class WebChapter(val title: String, val sourceUrl: String, val text: String)

/** Returns only selected chapter URLs while preserving the discovered reading order. */
internal fun orderedSelectedChapterUrls(discovered: List<String>, selected: Set<String>): List<String> =
    discovered.filter { it in selected }

internal fun extractChapterText(
    document: org.jsoup.nodes.Document,
    selector: String,
    selectorMode: String,
    removeSelectors: List<String> = emptyList(),
): String {
    val cleanDocument = document.clone()
    removeSelectors.filter(String::isNotBlank).forEach { rule ->
        runCatching { cleanDocument.select(rule).remove() }
    }
    val query = selector.trim().ifBlank { if (selectorMode.equals("XPath", true)) "//article" else "article" }
    val nodes = when (selectorMode.uppercase()) {
        "CSS" -> {
            val selected = cleanDocument.select(query)
            if (selected.isEmpty() && query == "article") listOfNotNull(findBestContentNode(cleanDocument))
            else selected
        }
        "XPATH" -> cleanDocument.selectXpath(query)
        else -> throw IllegalArgumentException("Modo de selector no válido: $selectorMode")
    }
    require(nodes.isNotEmpty()) { "El selector $selectorMode «$query» no encontró contenido." }
    return nodes.joinToString("\n\n") { it.text() }
        .replace(Regex("[\\t ]+"), " ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

/** Scores common article containers without executing page scripts or loading remote resources. */
internal fun findBestContentNode(document: org.jsoup.nodes.Document): org.jsoup.nodes.Element? {
    val candidates = document.select("article, main, [role=main], #content, .content, .chapter-content, .entry-content, .post-content")
    val pool = if (candidates.isEmpty()) listOf(document.body()) else candidates.toList()
    return pool.filterNotNull().map { node ->
        val textLength = node.text().length
        val paragraphText = node.select("p").sumOf { it.text().length }
        val paragraphCount = node.select("p").size
        val linkText = node.select("a").sumOf { it.text().length }
        val headingBonus = if (node.select("h1,h2").isNotEmpty()) 180 else 0
        val score = textLength + paragraphText * 0.7 + paragraphCount * 35 + headingBonus - linkText * 1.8
        node to score
    }.filter { it.first.text().length >= 120 }
        .maxByOrNull { it.second }?.first
}

internal fun extractChapterTitle(document: org.jsoup.nodes.Document, titleSelector: String): String {
    val selected = titleSelector.trim().takeIf(String::isNotBlank)
        ?.let { runCatching { document.select(it).first()?.text()?.trim() }.getOrNull() }
    return selected?.takeIf(String::isNotBlank) ?: document.title().ifBlank { "Capítulo" }
}

internal class WebBookImporter {
    suspend fun discoverChapterUrls(
        siteUrl: String,
        firstChapterUrl: String,
        maxChapters: Int = 100,
        onProgress: (String) -> Unit = {},
        profile: WebSiteProfile? = null,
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
            val page = connectWithRetry(current, followRedirects = false)
            val preferred = profile?.nextChapterSelector?.takeIf(String::isNotBlank)
                ?.let { runCatching { page.select(it).first() }.getOrNull() }
            val links = page.select("a[href]")
            val next = preferred ?: links.firstOrNull { link ->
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
            delay(profile?.requestDelayMillis?.coerceIn(500L, 15_000L) ?: 1200L)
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
        profile: WebSiteProfile? = null,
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
            val document = connectWithRetry(url, followRedirects = true)

            val activeSelector = profile?.contentSelector?.takeIf(String::isNotBlank) ?: selector
            val activeMode = profile?.selectorMode?.takeIf(String::isNotBlank) ?: selectorMode
            val text = extractChapterText(document, activeSelector, activeMode, profile?.removeSelectors.orEmpty())
                .replace(Regex("[\\t ]+"), " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            require(text.isNotBlank()) { "El selector $activeMode «$activeSelector» no encontró contenido en $url" }
            if (text.isNotBlank()) {
                chapters += WebChapter(extractChapterTitle(document, profile?.titleSelector.orEmpty()).ifBlank { "Capítulo ${index + 1}" }, url, text)
            }
            if (index < urls.lastIndex) delay(profile?.requestDelayMillis?.coerceIn(500L, 15_000L) ?: 1200L)
        }

        require(chapters.isNotEmpty()) { "No se encontró texto para crear el libro." }
        onProgress("Creando EPUB con ${chapters.size} capítulos…")
        destination.parentFile?.mkdirs()
        writeEpub(title.ifBlank { chapters.first().title }, chapters, destination)
        destination
    }

    private suspend fun connectWithRetry(url: String, followRedirects: Boolean): org.jsoup.nodes.Document {
        var lastError: IOException? = null
        for (attempt in 1..3) {
            try {
                return Jsoup.connect(url)
                    .userAgent("KronosRead/0.51.0 (Android reader)")
                    .timeout(20_000)
                    .maxBodySize(5 * 1024 * 1024)
                    .followRedirects(followRedirects)
                    .get()
            } catch (error: IOException) {
                lastError = error
                if (attempt < 3) delay(webRetryDelayMillis(attempt))
            }
        }
        throw IOException("No se pudo descargar $url después de 3 intentos: ${lastError?.message}", lastError)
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
