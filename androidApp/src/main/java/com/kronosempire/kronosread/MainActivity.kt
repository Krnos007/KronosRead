package com.kronosempire.kronosread

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { KronosReadApp(this) }
    }
}

private data class LocalBook(val id: String, val title: String, val path: String)

@OptIn(ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
private fun KronosReadApp(context: Context) {
    val books = remember { mutableStateListOf<LocalBook>().apply { addAll(loadBooks(context)) } }
    var selected by remember { mutableStateOf<LocalBook?>(null) }
    var content by remember { mutableStateOf("") }
    var darkMode by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val name = queryDisplayName(context, uri) ?: "Documento-${books.size + 1}.txt"
                val safeName = name.substringAfterLast('/').take(100)
                val target = File(context.filesDir, "library/${UUID.randomUUID()}-${safeName}")
                target.parentFile?.mkdirs()
                context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use(input::copyTo) }
                val book = LocalBook(UUID.randomUUID().toString(), safeName, target.absolutePath)
                books.add(book)
                saveBooks(context, books)
            }
        }
    }

    MaterialTheme(colorScheme = if (darkMode) androidx.compose.material3.darkColorScheme() else androidx.compose.material3.lightColorScheme()) {
        Scaffold(topBar = {
            TopAppBar(title = { Text(if (selected == null) "KronosRead" else selected!!.title) }, actions = {
                Text(if (darkMode) "Noche" else "Día", modifier = Modifier.clickable { darkMode = !darkMode }.padding(12.dp))
            })
        }) { padding ->
            Surface(Modifier.fillMaxSize().padding(padding)) {
                if (selected == null) {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Tu imperio de lectura, offline y sin límites.", style = MaterialTheme.typography.titleMedium)
                        Button(onClick = { picker.launch(arrayOf("text/plain", "text/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Importar archivo TXT") }
                        Text("Mi biblioteca (${books.size})", style = MaterialTheme.typography.titleLarge)
                        if (books.isEmpty()) Text("Todavía no hay libros. Importa un archivo TXT para comenzar.")
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(books, key = { it.id }) { book ->
                                Card(Modifier.fillMaxWidth().clickable {
                                    selected = book
                                    content = runCatching { File(book.path).readText() }.getOrDefault("No se pudo abrir este archivo.")
                                }) {
                                    Column(Modifier.padding(16.dp)) {
                                        Text(book.title, style = MaterialTheme.typography.titleMedium)
                                        Text("Archivo local · Disponible sin conexión", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        Text("Kronos Empire · Versión 0.1.0", style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { selected = null }) { Text("Biblioteca") }
                            Button(onClick = { selected?.let { saveProgress(context, it.id, 0) } }) { Text("Guardar progreso") }
                        }
                        LazyColumn { item { Text(content, style = MaterialTheme.typography.bodyLarge) } }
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

private fun loadBooks(context: Context): List<LocalBook> {
    val prefs = context.getSharedPreferences("kronosread_library", Context.MODE_PRIVATE)
    return prefs.getStringSet("books", emptySet()).orEmpty().mapNotNull { row ->
        val parts = row.split("|", limit = 3)
        if (parts.size == 3 && File(parts[2]).exists()) LocalBook(parts[0], parts[1], parts[2]) else null
    }
}

private fun saveBooks(context: Context, books: List<LocalBook>) {
    val rows = books.map { "${it.id}|${it.title.replace("|", "_")}|${it.path}" }.toSet()
    context.getSharedPreferences("kronosread_library", Context.MODE_PRIVATE).edit().putStringSet("books", rows).apply()
}

private fun saveProgress(context: Context, id: String, position: Int) {
    context.getSharedPreferences("kronosread_progress", Context.MODE_PRIVATE).edit().putInt(id, position).apply()
}
