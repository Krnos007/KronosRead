package com.kronosempire.kronosread

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp\nimport androidx.compose.ui.unit.sp
import com.kronosempire.kronosread.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { KronosReadApp(this) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KronosReadApp(context: Context) {
    val dao = remember { KronosReadDatabase.getInstance(context).kronosReadDao() }
    val scope = rememberCoroutineScope()
    var books by remember { mutableStateOf(emptyList<DocumentEntity>()) }
    var selected by remember { mutableStateOf<DocumentEntity?>(null) }
    var content by remember { mutableStateOf("") }
    var darkMode by remember { mutableStateOf(false) }
    var bookmarks by remember { mutableStateOf(emptyList<BookmarkEntity>()) }
    var searchQuery by remember { mutableStateOf("") }
    var fontSize by remember { mutableFloatStateOf(18f) }
    val scrollState = rememberScrollState()

    LaunchedEffect(Unit) { dao.observeDocuments().collectLatest { books = it } }
    LaunchedEffect(selected?.id) {
        val book = selected ?: return@LaunchedEffect
        dao.observeBookmarks(book.id).collectLatest { bookmarks = it }
    }
    LaunchedEffect(selected?.id, content) {
        val book = selected ?: return@LaunchedEffect
        if (content.isNotEmpty()) {
            val progress = dao.getProgress(book.id)
            if (progress != null) {
                androidx.compose.runtime.withFrameNanos { }
                scrollState.scrollTo(progress.position.coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(selected?.id) {
        val book = selected ?: return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { scrollState.value }
            .distinctUntilChanged()
            .debounce(800)
            .collectLatest { position ->
                dao.saveProgress(ReadingProgressEntity(book.id, position, System.currentTimeMillis()))
            }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching {
                val name = queryDisplayName(context, uri) ?: "Documento.txt"
                require(name.substringAfterLast('.', "").lowercase() in setOf("txt", "epub")) { "Formato no compatible todavía. Importa TXT o EPUB." }
                val safeName = name.substringAfterLast('/').take(100)
                val target = File(context.filesDir, "library/${UUID.randomUUID()}-${safeName}")
                target.parentFile?.mkdirs()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use(input::copyTo)
                    } ?: error("No se pudo leer el archivo.")
                }
                dao.insertDocument(DocumentEntity(UUID.randomUUID().toString(), safeName, target.absolutePath, System.currentTimeMillis()))
            }
        }
    }

    MaterialTheme(colorScheme = if (darkMode) darkColorScheme() else lightColorScheme()) {
        Scaffold(topBar = {
            TopAppBar(title = { Text(selected?.title ?: "KronosRead") }, actions = {
                Text(if (darkMode) "Noche" else "Día", Modifier.clickable { darkMode = !darkMode }.padding(12.dp))
            })
        }) { padding ->
            Surface(Modifier.fillMaxSize().padding(padding)) {
                if (selected == null) {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Tu imperio de lectura, offline y sin límites.", style = MaterialTheme.typography.titleMedium)
                        Button(onClick = { picker.launch(arrayOf("text/plain", "text/*", "application/epub+zip", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Importar TXT o EPUB")
                        }
                        Text("Mi biblioteca (${books.size})", style = MaterialTheme.typography.titleLarge)
                        if (books.isEmpty()) Text("Todavía no hay libros. Importa un archivo TXT o EPUB para comenzar.")
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(books, key = { it.id }) { book ->
                                Card(Modifier.fillMaxWidth().clickable {
                                    selected = book
                                    scope.launch {
                                        content = withContext(Dispatchers.IO) {
                                            runCatching {
                                                val file = File(book.localPath)
                                                if (file.extension.equals("epub", true)) EpubTextExtractor.extract(file) else file.readText()
                                            }.getOrElse { "No se pudo abrir el documento: ${it.message ?: "formato no compatible"}" }
                                        }
                                    }
                                }) {
                                    Column(Modifier.padding(16.dp)) {
                                        Text(book.title, style = MaterialTheme.typography.titleMedium)
                                        Text("Guardado en el dispositivo · Sin conexión", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        Text("Kronos Empire · Versión 0.3.0", style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { selected = null }) { Text("Biblioteca") }
                            Button(onClick = {
                                selected?.let { book -> scope.launch {
                                    dao.saveProgress(ReadingProgressEntity(book.id, scrollState.value, System.currentTimeMillis()))
                                } }
                            }) { Text("Guardar progreso") }
                            Button(onClick = {
                                selected?.let { book -> scope.launch {
                                    dao.insertBookmark(BookmarkEntity(UUID.randomUUID().toString(), book.id, scrollState.value,
                                        "Marcador ${bookmarks.size + 1}", System.currentTimeMillis()))
                                } }
                            }) { Text("Marcar") }
                        }
                        OutlinedTextField(value = searchQuery, onValueChange = { searchQuery = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Buscar en este libro") })
                        if (searchQuery.isNotBlank()) {
                            val hits = Regex(Regex.escape(searchQuery), RegexOption.IGNORE_CASE).findAll(content).count()
                            Text("$hits coincidencia(s)", style = MaterialTheme.typography.labelSmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("Tamaño ${fontSize.toInt()} sp")
                            TextButton(onClick = { fontSize = (fontSize - 1f).coerceAtLeast(12f) }) { Text("A−") }
                            TextButton(onClick = { fontSize = (fontSize + 1f).coerceAtMost(32f) }) { Text("A+") }
                        }
                        Text("Marcadores (${bookmarks.size})", style = MaterialTheme.typography.titleSmall)
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 120.dp)) {
                            items(bookmarks, key = { it.id }) { mark ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${mark.label} · posición ${mark.position}",
                                        Modifier.weight(1f).clickable { scope.launch { scrollState.scrollTo(mark.position) } }.padding(6.dp))
                                    Text("Eliminar", Modifier.clickable { scope.launch { dao.deleteBookmark(mark.id) } }.padding(6.dp),
                                        color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        Text(content, Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState), style = MaterialTheme.typography.bodyLarge.copy(fontSize = fontSize.sp))
                    }
                }
            }
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()
