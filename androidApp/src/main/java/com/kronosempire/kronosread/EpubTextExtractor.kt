package com.kronosempire.kronosread

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * EPUB 2/3 text extractor. Chapter resources are read in the order declared
 * by the package document spine. Original EPUB files remain untouched.
 * This is a text-reading fallback, not a full CSS/layout renderer.
 */
data class EpubChapter(val title: String, val text: String, val sourcePath: String = "")

object EpubTextExtractor {
    fun extract(file: File): String = extractChapters(file).joinToString("\n\n") { it.text }


    /**
     * Extracts the EPUB 2/3 cover image into app-private storage.
     * Returns null when the publication has no declared cover.
     */
    fun extractCover(file: File, outputFile: File): File? {
        if (!file.isFile || file.length() <= 0L) return null
        return runCatching {
            ZipFile(file).use { zip ->
                val container = zip.getEntry("META-INF/container.xml") ?: return@use null
                val containerXml = zip.getInputStream(container).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val packagePath = parsePackagePath(containerXml) ?: return@use null
                val packageEntry = zip.getEntry(packagePath) ?: return@use null
                val packageXml = zip.getInputStream(packageEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val manifest = linkedMapOf<String, Pair<String, String>>()
                var legacyCoverId: String? = null
                val parser = Xml.newPullParser()
                parser.setInput(StringReader(packageXml))
                while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "item" -> {
                                val id = parser.getAttributeValue(null, "id")
                                val href = parser.getAttributeValue(null, "href")
                                val media = parser.getAttributeValue(null, "media-type").orEmpty()
                                val properties = parser.getAttributeValue(null, "properties").orEmpty()
                                if (!id.isNullOrBlank() && !href.isNullOrBlank()) {
                                    manifest[id] = href to media
                                    if (properties.split(Regex("\\s+")).contains("cover-image")) legacyCoverId = id
                                }
                            }
                            "meta" -> if (parser.getAttributeValue(null, "name") == "cover") {
                                legacyCoverId = parser.getAttributeValue(null, "content")
                            }
                        }
                    }
                    parser.next()
                }
                val coverId = legacyCoverId ?: return@use null
                val (href, mediaType) = manifest[coverId] ?: return@use null
                if (!mediaType.startsWith("image/")) return@use null
                val basePath = packagePath.substringBeforeLast('/', "")
                val entryPath = resolveZipPath(basePath, href)
                val entry = zip.getEntry(entryPath) ?: return@use null
                if (entry.isDirectory || entry.size <= 0L || entry.size > 10L * 1024L * 1024L) return@use null
                val extension = when (mediaType.lowercase()) {
                    "image/jpeg", "image/jpg" -> ".jpg"
                    "image/png" -> ".png"
                    "image/webp" -> ".webp"
                    "image/gif" -> ".gif"
                    else -> return@use null
                }
                outputFile.parentFile?.mkdirs()
                val temporary = File(outputFile.parentFile, outputFile.name + ".tmp")
                zip.getInputStream(entry).use { input ->
                    temporary.outputStream().buffered().use { output ->
                        val buffer = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            require(total <= 10L * 1024L * 1024L) { "La portada supera el límite permitido." }
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (!temporary.renameTo(outputFile)) {
                    temporary.copyTo(outputFile, overwrite = true)
                    temporary.delete()
                }
                outputFile.takeIf { it.isFile && it.length() in 1..(10L * 1024L * 1024L) }
            }
        }.getOrNull()
    }

    fun extractChapters(file: File): List<EpubChapter> {
        ZipFile(file).use { zip ->
            val spinePaths = runCatching { readSpinePaths(zip) }.getOrDefault(emptyList())
            val entries = if (spinePaths.isNotEmpty()) {
                spinePaths.mapNotNull { path -> zip.getEntry(path)?.takeIf { isReadableChapter(it) } }
            } else {
                zip.entries().asSequence()
                    .filter { isReadableChapter(it) }
                    .sortedBy { it.name.lowercase() }
                    .toList()
            }
            require(entries.isNotEmpty()) { "El EPUB no contiene capítulos XHTML/HTML legibles." }
            val chapters = entries.mapIndexedNotNull { index, entry ->
                val source = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val chapterText = cleanHtml(source)
                if (chapterText.isBlank()) null else EpubChapter(
                    title = extractChapterTitle(source).ifBlank {
                        entry.name.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Capítulo ${index + 1}" }
                    },
                    text = chapterText,
                    sourcePath = entry.name
                )
            }
            require(chapters.isNotEmpty()) { "El EPUB no contiene texto legible." }
            return chapters
        }
    }

    private fun extractChapterTitle(source: String): String {
        val heading = Regex("(?is)<h[1-3][^>]*>(.*?)</h[1-3]>").find(source)?.groupValues?.get(1)
        val documentTitle = Regex("(?is)<title[^>]*>(.*?)</title>").find(source)?.groupValues?.get(1)
        return (heading ?: documentTitle).orEmpty()
            .replace(Regex("(?s)<[^>]+>"), " ")
            .let(::decodeEntities)
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)
    }

    private fun readSpinePaths(zip: ZipFile): List<String> {
        val container = zip.getEntry("META-INF/container.xml") ?: return emptyList()
        val containerXml = zip.getInputStream(container).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val packagePath = parsePackagePath(containerXml) ?: return emptyList()
        val packageEntry = zip.getEntry(packagePath) ?: return emptyList()
        val packageXml = zip.getInputStream(packageEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val (manifest, spineIds) = parsePackage(packageXml)
        val basePath = packagePath.substringBeforeLast('/', "")
        return spineIds.mapNotNull { id ->
            manifest[id]?.let { href -> resolveZipPath(basePath, href) }
        }
    }

    private fun parsePackagePath(xml: String): String? {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "rootfile") {
                return parser.getAttributeValue(null, "full-path")
            }
            parser.next()
        }
        return null
    }

    private fun parsePackage(xml: String): Pair<Map<String, String>, List<String>> {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        val manifest = linkedMapOf<String, String>()
        val spine = mutableListOf<String>()
        var inManifest = false
        var inSpine = false
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "manifest" -> inManifest = true
                    "spine" -> inSpine = true
                    "item" -> if (inManifest) {
                        val id = parser.getAttributeValue(null, "id")
                        val href = parser.getAttributeValue(null, "href")
                        val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
                        if (!id.isNullOrBlank() && !href.isNullOrBlank() &&
                            (mediaType.contains("xhtml", true) || mediaType.contains("html", true))
                        ) manifest[id] = href
                    }
                    "itemref" -> if (inSpine) {
                        parser.getAttributeValue(null, "idref")?.let(spine::add)
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "manifest" -> inManifest = false
                    "spine" -> inSpine = false
                }
            }
            parser.next()
        }
        return manifest to spine
    }

    private fun resolveZipPath(basePath: String, href: String): String {
        val relative = href.substringBefore('#').substringBefore('?').replace('\\', '/')
        val combined = if (relative.startsWith('/')) relative.trimStart('/') else
            listOf(basePath, relative).filter { it.isNotBlank() }.joinToString("/")
        val segments = mutableListOf<String>()
        combined.split('/').forEach { segment ->
            when (segment) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments.add(segment)
            }
        }
        return segments.joinToString("/")
    }

    private fun isReadableChapter(entry: ZipEntry): Boolean =
        !entry.isDirectory && entry.name.lowercase().let { name ->
            name.endsWith(".xhtml") || name.endsWith(".html") || name.endsWith(".htm")
        }

    private fun cleanHtml(source: String): String {
        val withoutHidden = source
            .replace(Regex("(?is)<(script|style|head)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)<br\\s*/?>|</(p|div|h[1-6]|li|tr|section|article)>"), "\n")
            .replace(Regex("(?s)<[^>]+>"), " ")
        return decodeEntities(withoutHidden)
            .replace(Regex("[\\t\\x0B\\f\\r ]+"), " ")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun decodeEntities(text: String): String = text
        .replace("&nbsp;", " ").replace("&amp;", "&")
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'")
        .replace(Regex("&#(\\d+);")) { match ->
            match.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: match.value
        }
}
