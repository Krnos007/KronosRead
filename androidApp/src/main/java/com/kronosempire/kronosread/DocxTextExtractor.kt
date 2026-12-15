package com.kronosempire.kronosread

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipFile

/**
 * Lightweight offline DOCX text extraction.
 * Reads the main WordprocessingML document part and keeps paragraph,
 * line-break and tab boundaries. It does not render Word page layout.
 */
object DocxTextExtractor {
    fun extract(file: File): String {
        require(file.isFile && file.canRead()) { "El archivo DOCX no existe o no se puede leer." }
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("word/document.xml")
                ?: error("El DOCX no contiene word/document.xml.")
            val output = StringBuilder()
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, null)
                while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                    when (parser.eventType) {
                        XmlPullParser.START_TAG -> when (parser.name) {
                            "t" -> output.append(parser.nextText())
                            "tab" -> output.append('\t')
                            "br", "cr" -> output.append('\n')
                        }
                        XmlPullParser.END_TAG -> when (parser.name) {
                            "p" -> output.append('\n')
                            "tc" -> output.append('\t')
                            "tr" -> output.append('\n')
                        }
                    }
                    parser.next()
                }
            }
            val text = output.toString()
                .replace(Regex("[\\t ]+\\n"), "\n")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            require(text.isNotBlank()) { "El DOCX no contiene texto legible." }
            return text
        }
    }
}
