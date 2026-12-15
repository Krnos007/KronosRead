package com.kronosempire.kronosread

import java.io.File
import java.util.zip.ZipFile

/**
 * Lightweight EPUB 2/3 text extractor. It reads XHTML spine-like resources in
 * archive order and keeps the original EPUB untouched in private app storage.
 * This is a text-reading fallback, not a full CSS/layout renderer.
 */
object EpubTextExtractor {
    fun extract(file: File): String {
        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence()
                .filter { !it.isDirectory && it.name.lowercase().let { n -> n.endsWith(".xhtml") || n.endsWith(".html") || n.endsWith(".htm") } }
                .sortedBy { it.name.lowercase() }
                .toList()
            require(entries.isNotEmpty()) { "El EPUB no contiene capítulos XHTML/HTML legibles." }
            return entries.joinToString("\n\n") { entry ->
                zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { reader ->
                    cleanHtml(reader.readText())
                }
            }.trim().also { require(it.isNotBlank()) { "El EPUB no contiene texto legible." } }
        }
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
