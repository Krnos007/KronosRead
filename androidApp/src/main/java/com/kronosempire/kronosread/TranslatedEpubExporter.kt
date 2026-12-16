package com.kronosempire.kronosread

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.jsoup.nodes.Document
import java.io.File
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Rebuilds an EPUB while retaining its package, spine, navigation, styles,
 * fonts, images and other resources. Only translated chapter body text and
 * the package language metadata are replaced.
 */
object TranslatedEpubExporter {
    private const val MAX_ENTRY_BYTES = 512L * 1024L * 1024L
    private const val MAX_REWRITE_ENTRY_BYTES = 20L * 1024L * 1024L
    private const val MAX_TOTAL_BYTES = 1024L * 1024L * 1024L

    fun export(
        source: File,
        output: OutputStream,
        translatedChapters: Map<String, String>,
        targetLanguage: String
    ): Int {
        require(source.isFile && source.canRead()) { "No se puede leer el EPUB original." }
        require(translatedChapters.isNotEmpty()) { "No hay capítulos traducidos para exportar." }
        require(translatedChapters.values.all { it.isNotBlank() }) { "Hay capítulos sin traducción." }
        val safeLanguage = targetLanguage.trim().lowercase()
        require(safeLanguage.matches(Regex("[a-z]{2,3}(-[a-z0-9]{2,8})*"))) { "Código de idioma no válido." }

        ZipFile(source).use { input ->
            val mimeEntry = input.getEntry("mimetype")
                ?: error("El EPUB no contiene la entrada mimetype obligatoria.")
            val mime = input.getInputStream(mimeEntry).use { it.readBytes().toString(Charsets.US_ASCII) }
            require(mime == "application/epub+zip") { "El archivo no es un EPUB válido." }

            val available = input.entries().asSequence().map { it.name }.toSet()
            val missing = translatedChapters.keys.filter { it !in available }
            require(missing.isEmpty()) { "No se encontraron capítulos del EPUB: ${missing.take(3).joinToString()}" }

            val packagePath = readPackagePath(input)
                ?: error("No se encontró el documento OPF del EPUB.")
            val zip = ZipOutputStream(output.buffered())
            var totalBytes = 0L
            var replaced = 0
            try {
                val mimeBytes = mime.toByteArray(Charsets.US_ASCII)
                val crc = CRC32().apply { update(mimeBytes) }
                val storedMime = ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = mimeBytes.size.toLong()
                    compressedSize = mimeBytes.size.toLong()
                    this.crc = crc.value
                }
                zip.putNextEntry(storedMime)
                zip.write(mimeBytes)
                zip.closeEntry()

                val entries = input.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.name == "mimetype") continue
                    val chapterTranslation = translatedChapters[entry.name]
                    if (chapterTranslation != null || entry.name == packagePath) {
                        val original = readBounded(input, entry, MAX_REWRITE_ENTRY_BYTES)
                        val rewritten = if (chapterTranslation != null) {
                            replaced++
                            translateXhtml(original, chapterTranslation).toByteArray(Charsets.UTF_8)
                        } else {
                            updatePackageLanguage(original, safeLanguage).toByteArray(Charsets.UTF_8)
                        }
                        totalBytes += rewritten.size
                        require(totalBytes <= MAX_TOTAL_BYTES) { "El EPUB supera el límite de 1 GB." }
                        zip.putNextEntry(ZipEntry(entry.name).apply {
                            if (entry.time >= 0L) time = entry.time
                        })
                        zip.write(rewritten)
                        zip.closeEntry()
                    } else {
                        zip.putNextEntry(ZipEntry(entry.name).apply {
                            if (entry.time >= 0L) time = entry.time
                        })
                        totalBytes += copyBounded(input, entry, zip, MAX_ENTRY_BYTES, MAX_TOTAL_BYTES - totalBytes)
                        zip.closeEntry()
                    }
                }
                require(replaced == translatedChapters.size) { "No se pudieron incorporar todos los capítulos traducidos." }
                zip.finish()
            } finally {
                zip.close()
            }
            return replaced
        }
    }

    private fun readBounded(zip: ZipFile, entry: ZipEntry, limit: Long): ByteArray {
        require(entry.size <= limit || entry.size == -1L) { "Entrada demasiado grande: ${entry.name}" }
        return zip.getInputStream(entry).use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                require(total <= limit) { "Entrada demasiado grande: ${entry.name}" }
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }
    }

    private fun copyBounded(zip: ZipFile, entry: ZipEntry, output: ZipOutputStream, entryLimit: Long, totalLimit: Long): Long {
        require(entry.size <= entryLimit || entry.size == -1L) { "Entrada demasiado grande: ${entry.name}" }
        return zip.getInputStream(entry).use { stream ->
            val buffer = ByteArray(8192)
            var copied = 0L
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                copied += count
                require(copied <= entryLimit && copied <= totalLimit) { "El EPUB supera los límites permitidos." }
                output.write(buffer, 0, count)
            }
            copied
        }
    }

    private fun readPackagePath(zip: ZipFile): String? {
        val entry = zip.getEntry("META-INF/container.xml") ?: return null
        val document = Jsoup.parse(readBounded(zip, entry, 5L * 1024L * 1024L).toString(Charsets.UTF_8), "", Parser.xmlParser())
        val path = document.getElementsByTag("rootfile").firstOrNull()?.attr("full-path").orEmpty()
        return path.takeIf { it.isNotBlank() && !it.startsWith("/") && !it.split('/').contains("..") }
    }

    private fun updatePackageLanguage(bytes: ByteArray, language: String): String {
        val document = Jsoup.parse(bytes.toString(Charsets.UTF_8), "", Parser.xmlParser())
        val metadata = document.getElementsByTag("metadata").firstOrNull()
            ?: error("El OPF no contiene metadatos.")
        val languageElement = document.getElementsByTag("dc:language").firstOrNull()
            ?: document.getElementsByTag("language").firstOrNull()
            ?: metadata.appendElement("dc:language")
        languageElement.text(language)
        return document.outputSettings()
            .syntax(Document.OutputSettings.Syntax.xml)
            .escapeMode(org.jsoup.nodes.Entities.EscapeMode.xhtml)
            .charset(Charsets.UTF_8)
            .prettyPrint(false)
            .let { document.outerHtml() }
    }

    private fun translateXhtml(bytes: ByteArray, translation: String): String {
        val document = Jsoup.parse(bytes.toString(Charsets.UTF_8), "", Parser.xmlParser())
        val body = document.getElementsByTag("body").firstOrNull()
            ?: error("Un capítulo XHTML no contiene body.")
        // Preserve embedded images; all other chapter resources remain untouched in the archive.
        val images = body.getElementsByTag("img").map { it.clone() }
        body.empty()
        translation.trim().split(Regex("\\n\\s*\\n+"))
            .map { it.replace(Regex("\\s*\\n\\s*"), " ").trim() }
            .filter { it.isNotBlank() }
            .forEach { paragraph -> body.appendElement("p").text(paragraph) }
        images.forEach(body::appendChild)
        document.outputSettings()
            .syntax(Document.OutputSettings.Syntax.xml)
            .escapeMode(org.jsoup.nodes.Entities.EscapeMode.xhtml)
            .charset(Charsets.UTF_8)
            .prettyPrint(false)
        return document.outerHtml()
    }
}
