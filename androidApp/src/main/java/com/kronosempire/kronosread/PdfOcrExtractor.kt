package com.kronosempire.kronosread

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.android.gms.tasks.Tasks
import java.io.File

/** Offline OCR for scanned PDFs using the bundled on-device Latin model. */
internal object PdfOcrExtractor {
    private const val MAX_PAGES = 250
    private const val RENDER_WIDTH = 1200
    private const val MAX_RENDER_HEIGHT = 1800

    fun extract(
        file: File,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): String {
        require(file.isFile && file.canRead()) { "El PDF no existe o no se puede leer." }
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try {
            PdfRenderer(descriptor)
        } catch (error: Throwable) {
            descriptor.close()
            throw error
        }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val total = renderer.pageCount
            require(total in 1..MAX_PAGES) {
                "El OCR admite documentos de 1 a $MAX_PAGES páginas por operación."
            }
            val output = StringBuilder()
            for (index in 0 until total) {
                val page = renderer.openPage(index)
                val bitmap: Bitmap
                try {
                    val scale = minOf(
                        RENDER_WIDTH.toFloat() / page.width,
                        MAX_RENDER_HEIGHT.toFloat() / page.height
                    )
                    val width = (page.width * scale).toInt().coerceAtLeast(1)
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                } finally {
                    page.close()
                }
                try {
                    val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
                    if (result.text.isNotBlank()) {
                        if (output.isNotEmpty()) output.append("\n\n")
                        output.append(result.text.trim())
                        require(output.length <= 10_000_000) {
                            "El resultado del OCR supera el límite de 10 millones de caracteres."
                        }
                    }
                } finally {
                    bitmap.recycle()
                }
                onProgress(index + 1, total)
            }
            return output.toString().trim()
        } finally {
            recognizer.close()
            renderer.close()
            descriptor.close()
        }
    }
}
