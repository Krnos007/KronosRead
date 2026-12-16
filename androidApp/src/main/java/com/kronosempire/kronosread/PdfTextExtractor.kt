package com.kronosempire.kronosread

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/** Extracts selectable PDF text locally. Image-only/scanned PDFs use PdfReader. */
internal object PdfTextExtractor {
    @Volatile private var initialized = false

    fun extract(context: Context, file: File): String {
        require(file.isFile && file.canRead()) { "El PDF no existe o no se puede leer." }
        if (!initialized) synchronized(this) {
            if (!initialized) {
                PDFBoxResourceLoader.init(context.applicationContext)
                initialized = true
            }
        }
        PDDocument.load(file).use { document ->
            require(!document.isEncrypted) { "El PDF está protegido con contraseña y no se puede extraer su texto." }
            return PDFTextStripper().getText(document).trim()
        }
    }
}
