package com.kronosempire.kronosread

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun PdfReader(
    file: File,
    modifier: Modifier = Modifier,
    initialPage: Int = 0,
    onPageChanged: (Int) -> Unit = {}
) {
    var pageIndex by remember(file.absolutePath) { mutableStateOf(0) }
    var pageCount by remember(file.absolutePath) { mutableStateOf(0) }
    var bitmap by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var error by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    val pageScroll = rememberScrollState()

    LaunchedEffect(file.absolutePath, initialPage) {
        pageIndex = initialPage.coerceAtLeast(0)
    }

    LaunchedEffect(file.absolutePath, pageIndex) {
        bitmap = null
        error = null
        pageScroll.scrollTo(0)
        val result = runCatching {
            withContext(Dispatchers.IO) { renderPdfPage(file, pageIndex) }
        }
        result.onSuccess { (rendered, count) ->
            bitmap = rendered
            pageCount = count
        }.onFailure {
            error = it.message ?: "No se pudo renderizar esta página PDF."
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0) {
                Text("Anterior")
            }
            Text(
                if (pageCount > 0) "Página ${pageIndex + 1} de $pageCount" else "Cargando PDF…",
                style = MaterialTheme.typography.labelLarge
            )
            TextButton(
                onClick = { if (pageIndex + 1 < pageCount) pageIndex++ },
                enabled = pageCount > 0 && pageIndex + 1 < pageCount
            ) {
                Text("Siguiente")
            }
        }
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            when {
                bitmap != null -> {
                    val page = bitmap!!
                    Image(
                        bitmap = page.asImageBitmap(),
                        contentDescription = "Página ${pageIndex + 1} del documento PDF",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth()
                            .aspectRatio(page.width.toFloat() / page.height.toFloat())
                            .verticalScroll(pageScroll)
                    )
                }
                error != null -> Text(
                    "No se pudo abrir el PDF: $error",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
                else -> CircularProgressIndicator()
            }
        }
    }
}

private fun renderPdfPage(file: File, pageIndex: Int): Pair<Bitmap, Int> {
    require(file.isFile && file.canRead()) { "El archivo PDF no existe o no se puede leer." }
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer = try {
        PdfRenderer(descriptor)
    } catch (error: Throwable) {
        descriptor.close()
        throw error
    }
    try {
        val count = renderer.pageCount
        require(count > 0) { "El PDF no contiene páginas." }
        val page = renderer.openPage(pageIndex.coerceIn(0, count - 1))
        try {
            val width = 1400
            val height = (width.toFloat() * page.height / page.width)
                .toInt().coerceAtLeast(1)
            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return image to count
        } finally {
            page.close()
        }
    } finally {
        renderer.close()
        descriptor.close()
    }
}
