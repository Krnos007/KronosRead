package com.kronosempire.kronosread

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.kronosempire.kronosread.data.*
import com.kronosempire.kronosread.translation.CachedTranslationProvider
import com.kronosempire.kronosread.speech.AndroidSpeechController
import com.kronosempire.kronosread.web.WebBookImporter
import com.kronosempire.kronosread.web.orderedSelectedChapterUrls
import com.kronosempire.kronosread.web.WebSiteProfile
import com.kronosempire.kronosread.web.WebSiteProfileStore
import com.kronosempire.kronosread.processing.TextProcessingEngine
import com.kronosempire.kronosread.processing.CleanupOptions
import com.kronosempire.kronosread.processing.CleanupPreview
import com.kronosempire.kronosread.processing.ContextualFilterEngine
import com.kronosempire.kronosread.processing.ContextualFilterRule
import com.kronosempire.kronosread.processing.FoldedFragment
import com.kronosempire.kronosread.processing.ContextualFilterPreview
import com.kronosempire.kronosread.processing.FilterAction
import com.kronosempire.kronosread.processing.FilterRuleExchangeCodec
import com.kronosempire.kronosread.processing.RuleExchangePreview
import com.kronosempire.kronosread.processing.ContextualFilterRuleStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipFile

class MainActivity : ComponentActivity() {
    private val incomingUri = mutableStateOf<Uri?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingUri.value = intent?.data ?: intent?.getParcelableExtra(android.content.Intent.EXTRA_STREAM)
        setContent { KronosReadApp(this, incomingUri.value) { incomingUri.value = null } }
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingUri.value = intent.data ?: intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM)
    }
}

private data class LoadedBookContent(val text: String, val chapters: List<EpubChapter>, val usePdfRenderer: Boolean = false)
private data class PendingEpubExport(val sourcePath: String, val title: String, val translations: Map<String, String>, val targetLanguage: String)

private suspend fun extractBookContent(context: Context, file: File): LoadedBookContent = withContext(Dispatchers.IO) {
    require(file.isFile && file.canRead()) { "El archivo no existe o KronosRead no puede leerlo." }
    when (file.extension.lowercase()) {
        "epub" -> {
            val chapters = EpubTextExtractor.extractChapters(file)
            LoadedBookContent(chapters.joinToString("\n\n") { it.text }, chapters)
        }
        "docx" -> LoadedBookContent(DocxTextExtractor.extract(file), emptyList())
        "pdf" -> {
            val text = runCatching { PdfTextExtractor.extract(context, file) }.getOrNull().orEmpty().trim()
            if (text.isNotBlank()) LoadedBookContent(text, emptyList())
            else {
                val cachedOcr = pdfOcrCacheFile(context, file)
                val recognized = if (cachedOcr.isFile) cachedOcr.readText(Charsets.UTF_8).trim() else ""
                if (recognized.isNotBlank()) LoadedBookContent(recognized, emptyList())
                else LoadedBookContent("", emptyList(), usePdfRenderer = true)
            }
        }
        "txt" -> {
            val text = file.readText(Charsets.UTF_8).removePrefix("\uFEFF").trim()
            require(text.isNotBlank()) { "El archivo de texto está vacío o no contiene texto legible." }
            LoadedBookContent(text, emptyList())
        }
        else -> error("Formato no compatible. Usa EPUB, PDF, TXT o DOCX.")
    }
}

private fun pdfOcrCacheFile(context: Context, file: File): File {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    val key = digest.digest().joinToString("") { "%02x".format(it) }
    return File(File(context.filesDir, "pdf_ocr"), "$key.txt")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KronosReadApp(context: Context, incomingUri: Uri?, onIncomingConsumed: () -> Unit) {
    val dao = remember { KronosReadDatabase.getInstance(context).kronosReadDao() }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var showAbout by remember { mutableStateOf(false) }
    var books by remember { mutableStateOf(emptyList<DocumentEntity>()) }
    var selected by remember { mutableStateOf<DocumentEntity?>(null) }
    var content by remember { mutableStateOf("") }
    var isLoadingContent by remember { mutableStateOf(false) }
    var contentLoadError by remember { mutableStateOf<String?>(null) }
    var pdfUseVisualReader by remember { mutableStateOf(false) }
    var pdfOcrInProgress by remember { mutableStateOf(false) }
    var pdfOcrProgress by remember { mutableStateOf("") }
    var epubChapters by remember { mutableStateOf(emptyList<EpubChapter>()) }
    var selectedChapterIndex by remember { mutableIntStateOf(0) }
    var chapterMenuOpen by remember { mutableStateOf(false) }
    var readerTextLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val preferences = remember(context) { context.getSharedPreferences("kronosread_settings", Context.MODE_PRIVATE) }
    val filterRuleStore = remember(preferences) { ContextualFilterRuleStore(preferences) }
    val webSiteProfileStore = remember(preferences) { WebSiteProfileStore(preferences) }
    var readerTheme by remember { mutableStateOf(preferences.getString("readerTheme", "Claro") ?: "Claro") }
    var immersiveMode by remember { mutableStateOf(false) }
    var warmLightIntensity by remember { mutableFloatStateOf(preferences.getFloat("warmLightIntensity", 0f)) }
    var themeMenuOpen by remember { mutableStateOf(false) }
    var bookmarks by remember { mutableStateOf(emptyList<BookmarkEntity>()) }
    var searchQuery by remember { mutableStateOf("") }
    var fontSize by remember { mutableFloatStateOf(preferences.getFloat("fontSize", 18f)) }
    var lineSpacing by remember { mutableFloatStateOf(preferences.getFloat("lineSpacing", 1.55f)) }
    var textAlignment by remember { mutableStateOf(preferences.getString("textAlignment", "Justificado") ?: "Justificado") }
    var showReaderTools by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var libraryFilter by remember { mutableStateOf("Todos") }
    var libraryQuery by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var statusFilter by remember { mutableStateOf("Todos") }
    var collectionFilter by remember { mutableStateOf("Todas") }
    var editingBook by remember { mutableStateOf<DocumentEntity?>(null) }
    var editCollection by remember { mutableStateOf("") }
    var editingMetadataBook by remember { mutableStateOf<DocumentEntity?>(null) }
    var editBookTitle by remember { mutableStateOf("") }
    var editBookAuthor by remember { mutableStateOf("") }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var backupError by remember { mutableStateOf<String?>(null) }
    var sortMode by remember { mutableStateOf("Última lectura") }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var gridMode by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    var pdfInitialPage by remember { mutableIntStateOf(0) }
    var pdfCurrentPage by remember { mutableIntStateOf(0) }
    var pdfProgressReady by remember { mutableStateOf(false) }
    var pendingIncoming by remember { mutableStateOf<Uri?>(null) }
    var isAddingIncoming by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var showWebImport by remember { mutableStateOf(false) }
    var webBookTitle by remember { mutableStateOf("") }
    var webSiteUrl by remember { mutableStateOf("") }
    var webFirstChapterUrl by remember { mutableStateOf("") }
    var detectedWebUrls by remember { mutableStateOf(emptyList<String>()) }
    var selectedWebUrls by remember { mutableStateOf<Set<String>>(emptySet()) }
    var webCssSelector by remember { mutableStateOf("article") }
    var webSelectorMode by remember { mutableStateOf(preferences.getString("webSelectorMode", "CSS") ?: "CSS") }
    var webTitleSelector by remember { mutableStateOf("h1") }
    var webRemoveSelectors by remember { mutableStateOf(".advertisement, .ads, .share-buttons, .navigation") }
    var activeWebProfile by remember { mutableStateOf<WebSiteProfile?>(null) }
    var webProfileStatus by remember { mutableStateOf<String?>(null) }
    var webProfileCount by remember { mutableIntStateOf(webSiteProfileStore.all().size) }
    var isDownloadingWeb by remember { mutableStateOf(false) }
    var webImportStatus by remember { mutableStateOf<String?>(null) }
    var webImportError by remember { mutableStateOf<String?>(null) }
    var sourceLanguage by remember { mutableStateOf("en") }
    var targetLanguage by remember { mutableStateOf("es") }
    var translatedContent by remember { mutableStateOf<String?>(null) }
    var showBilingualTranslation by remember { mutableStateOf(false) }
    var translationError by remember { mutableStateOf<String?>(null) }
    var isTranslating by remember { mutableStateOf(false) }
    var translationGeneration by remember { mutableIntStateOf(0) }
    var exportingTranslatedEpub by remember { mutableStateOf(false) }
    var translatedEpubStatus by remember { mutableStateOf<String?>(null) }
    var translatedEpubError by remember { mutableStateOf<String?>(null) }
    var pendingTranslatedEpub by remember { mutableStateOf<PendingEpubExport?>(null) }
    var speechReady by remember { mutableStateOf(false) }
    var isSpeaking by remember { mutableStateOf(false) }
    var speechPosition by remember { mutableIntStateOf(0) }
    var speechRange by remember { mutableStateOf<IntRange?>(null) }
    var speechRate by remember { mutableFloatStateOf(preferences.getFloat("speechRate", 1.0f).coerceIn(0.5f, 2.0f)) }
    var speechPitch by remember { mutableFloatStateOf(preferences.getFloat("speechPitch", 1.0f).coerceIn(0.7f, 1.5f)) }
    var sleepTimerActive by remember { mutableStateOf(false) }
    var sleepTimerMinutes by remember { mutableIntStateOf(0) }
    var sleepTimerJob by remember { mutableStateOf<Job?>(null) }
    var speechError by remember { mutableStateOf<String?>(null) }
    var showProcessing by remember { mutableStateOf(false) }
    var regexPattern by remember { mutableStateOf("") }
    var regexReplacement by remember { mutableStateOf("") }
    var regexIgnoreCase by remember { mutableStateOf(true) }
    var regexPreviewText by remember { mutableStateOf<String?>(null) }
    var regexMatches by remember { mutableIntStateOf(0) }
    var processingError by remember { mutableStateOf<String?>(null) }
    var processingStatus by remember { mutableStateOf<String?>(null) }
    var cleanupPreview by remember { mutableStateOf<CleanupPreview?>(null) }
    var cleanupDuplicates by remember { mutableStateOf(true) }
    var cleanupPromotions by remember { mutableStateOf(true) }
    var cleanupNavigation by remember { mutableStateOf(true) }
    var cleanupWatermarks by remember { mutableStateOf(true) }
    var filterPattern by remember { mutableStateOf("") }
    var filterCategory by remember { mutableStateOf("Contenido filtrado") }
    var filterReplacement by remember { mutableStateOf("") }
    var filterAction by remember { mutableStateOf(FilterAction.FOLD) }
    var activeFoldFragments by remember { mutableStateOf(emptyList<FoldedFragment>()) }
    var expandedFoldIds by remember { mutableStateOf(emptySet<String>()) }
    var filterPreview by remember { mutableStateOf<ContextualFilterPreview?>(null) }
    var savedFilterRules by remember { mutableStateOf(emptyList<ContextualFilterRule>()) }
    var filterRuleName by remember { mutableStateOf("Nueva regla") }
    var editingFilterRuleId by remember { mutableStateOf<String?>(null) }
    var filterRuleScopeBookId by remember { mutableStateOf<String?>(null) }
    var filterRuleIgnoreCase by remember { mutableStateOf(true) }
    var pendingRuleImport by remember { mutableStateOf<RuleExchangePreview?>(null) }
    val readerAnnotatedText = remember(content, activeFoldFragments, expandedFoldIds, speechRange, isSpeaking) {
        buildAnnotatedString {
            var cursor = 0
            activeFoldFragments.forEach { fragment ->
                val start = content.indexOf(fragment.marker, cursor)
                if (start >= cursor) {
                    append(content.substring(cursor, start))
                    if (fragment.dimmed) {
                        pushStyle(SpanStyle(color = Color(0xFF888888)))
                        append(fragment.originalText)
                        pop()
                    } else {
                        pushStringAnnotation("kronos-fold", fragment.id)
                        if (fragment.id in expandedFoldIds) {
                            append(fragment.originalText)
                            append("〔ocultar〕")
                        } else {
                            append("〔" + fragment.category + " · mostrar〕")
                        }
                        pop()
                    }
                    cursor = start + fragment.marker.length
                }
            }
            append(content.substring(cursor))
            if (activeFoldFragments.isEmpty()) {
                val range = speechRange
                if (isSpeaking && range != null && !range.isEmpty()) {
                    val start = range.first.coerceIn(0, content.length)
                    val end = (range.last + 1).coerceIn(start, content.length)
                    if (end > start) addStyle(
                        SpanStyle(background = Color(0xFFFFD54F), color = Color(0xFF241D12)),
                        start,
                        end
                    )
                }
            }
        }
    }

    val readerSpeechText = remember(content, activeFoldFragments) {
        activeFoldFragments.fold(content) { text, fragment ->
            text.replace(fragment.marker, fragment.originalText)
        }
    }

    var filterRuleError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(speechRange, isSpeaking, readerTextLayout) {
        val range = speechRange
        val layout = readerTextLayout
        if (isSpeaking && activeFoldFragments.isEmpty() && range != null && !range.isEmpty() && layout != null && content.isNotEmpty()) {
            val offset = range.first.coerceIn(0, content.length)
            val line = layout.getLineForOffset(offset)
            val lineTop = layout.getLineTop(line).toInt()
            val viewport = scrollState.viewportSize
            if (viewport > 0) {
                val target = (lineTop - viewport / 3).coerceIn(0, scrollState.maxValue)
                val current = scrollState.value
                if (kotlin.math.abs(target - current) > viewport / 5) {
                    scrollState.animateScrollTo(target)
                }
            }
        }
    }

    val speechController = remember(context) {
        AndroidSpeechController(
            context = context,
            onReady = { speechReady = it },
            onSpeakingChanged = { isSpeaking = it },
            onProgress = { speechPosition = it },
            onHighlight = { speechRange = it },
            reportError = { speechError = it }
        )
    }
    DisposableEffect(speechController) {
        onDispose {
            sleepTimerJob?.cancel()
            speechController.close()
        }
    }
    DisposableEffect(immersiveMode) {
        val window = (context as? ComponentActivity)?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        if (immersiveMode) controller?.hide(WindowInsetsCompat.Type.systemBars())
        else controller?.show(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    LaunchedEffect(speechRate, speechPitch) {
        speechController.setRate(speechRate)
        speechController.setPitch(speechPitch)
        preferences.edit()
            .putFloat("speechRate", speechRate)
            .putFloat("speechPitch", speechPitch)
            .apply()
    }
    LaunchedEffect(selected?.id) {
        activeFoldFragments = emptyList()
        expandedFoldIds = emptySet()
        translationGeneration++
        translatedContent = null
        translationError = null
        selectedChapterIndex = 0
        showBilingualTranslation = false
        speechController.stop()
        speechPosition = 0
        speechError = null
    }
    LaunchedEffect(incomingUri) { if (incomingUri != null) pendingIncoming = incomingUri }
    LaunchedEffect(webSiteUrl) {
        val profile = withContext(Dispatchers.IO) { webSiteProfileStore.findForUrl(webSiteUrl) }
        if (profile != null) {
            activeWebProfile = profile
            webCssSelector = profile.contentSelector
            webSelectorMode = profile.selectorMode
            webTitleSelector = profile.titleSelector
            webRemoveSelectors = profile.removeSelectors.joinToString(", ")
            webProfileStatus = "Perfil aplicado automáticamente: ${profile.displayName}"
        } else {
            activeWebProfile = null
            webProfileStatus = null
        }
    }
    fun openBook(book: DocumentEntity) {
        scope.launch { dao.updateDocument(book.copy(lastOpenedAt = System.currentTimeMillis(), readingStatus = if (book.readingStatus == "Pendiente") "Leyendo" else book.readingStatus)) }
        selected = book
        scope.launch {
            isLoadingContent = true
            contentLoadError = null
            content = ""
            val loaded = runCatching { extractBookContent(context, File(book.localPath)) }
            readerTextLayout = null
            loaded.onSuccess { content = it.text; epubChapters = it.chapters; selectedChapterIndex = 0; pdfUseVisualReader = it.usePdfRenderer }
            loaded.onFailure { contentLoadError = it.message ?: "No se pudo extraer el texto del documento."; epubChapters = emptyList(); selectedChapterIndex = 0; pdfUseVisualReader = false }
            isLoadingContent = false
        }
    }
    val lastReadBook = books.filter { it.lastOpenedAt > 0L }.maxByOrNull { it.lastOpenedAt }
    val visibleBooks = remember(books, libraryFilter, libraryQuery, sortMode, favoritesOnly, statusFilter, collectionFilter) {
        val filtered = books.filter { book ->
            val extension = book.localPath.substringAfterLast('.', "").uppercase()
            val matchesType = libraryFilter == "Todos" || extension == libraryFilter
            val matchesSearch = libraryQuery.isBlank() || book.title.contains(libraryQuery.trim(), ignoreCase = true) || book.author.contains(libraryQuery.trim(), ignoreCase = true)
            val matchesFavorite = !favoritesOnly || book.isFavorite
            val matchesStatus = statusFilter == "Todos" || book.readingStatus == statusFilter
            val matchesCollection = collectionFilter == "Todas" || book.collectionName == collectionFilter
            matchesType && matchesSearch && matchesFavorite && matchesStatus && matchesCollection
        }
        when (sortMode) {
            "Nombre A-Z" -> filtered.sortedBy { it.title.lowercase() }
            "Fecha añadida" -> filtered.sortedByDescending { it.importedAt }
            else -> filtered.sortedByDescending { it.lastOpenedAt }
        }
    }

    LaunchedEffect(filterRuleStore) { savedFilterRules = filterRuleStore.loadAll() }
    LaunchedEffect(Unit) { dao.observeDocuments().collectLatest { books = it } }
    LaunchedEffect(selected?.id) {
        val book = selected ?: return@LaunchedEffect
        dao.observeBookmarks(book.id).collectLatest { bookmarks = it }
    }
    LaunchedEffect(selected?.id, pdfUseVisualReader) {
        val book = selected ?: return@LaunchedEffect
        pdfProgressReady = false
        if (pdfUseVisualReader) {
            val savedPage = dao.getProgress(book.id)?.position ?: 0
            pdfInitialPage = savedPage.coerceAtLeast(0)
            pdfCurrentPage = pdfInitialPage
        } else {
            pdfInitialPage = 0
            pdfCurrentPage = 0
        }
        pdfProgressReady = true
    }
    LaunchedEffect(selected?.id, content) {
        val book = selected ?: return@LaunchedEffect
        if (content.isNotEmpty()) {
            // Never inherit the previous book's scroll offset when this book has no saved progress.
            scrollState.scrollTo(0)
            val progress = dao.getProgress(book.id)
            if (progress != null) {
                androidx.compose.runtime.withFrameNanos { }
                scrollState.scrollTo(progress.position.coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(selected?.id, pdfUseVisualReader) {
        val book = selected ?: return@LaunchedEffect
        if (pdfUseVisualReader) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { scrollState.value }
            .distinctUntilChanged()
            .debounce(800)
            .collectLatest { position ->
                dao.saveProgress(ReadingProgressEntity(book.id, position, System.currentTimeMillis()))
            }
    }

    val translatedEpubLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/epub+zip")) { uri: Uri? ->
        val pending = pendingTranslatedEpub
        if (uri != null && pending != null) scope.launch {
            exportingTranslatedEpub = true
            translatedEpubError = null
            translatedEpubStatus = "Creando EPUB traducido…"
            runCatching {
                withContext(Dispatchers.IO) {
                    val temporary = File(context.cacheDir, "kronos-translated-${UUID.randomUUID()}.epub")
                    try {
                        val count = temporary.outputStream().buffered().use { output ->
                            TranslatedEpubExporter.export(
                                File(pending.sourcePath), output, pending.translations, pending.targetLanguage
                            )
                        }
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            temporary.inputStream().buffered().use { it.copyTo(output) }
                        } ?: error("Android no permitió guardar el EPUB.")
                        count
                    } finally {
                        temporary.delete()
                    }
                }
            }.onSuccess { count ->
                translatedEpubStatus = "EPUB traducido exportado: $count capítulo(s)."
            }.onFailure { error ->
                translatedEpubError = error.message ?: "No se pudo exportar el EPUB."
                translatedEpubStatus = null
            }
            pendingTranslatedEpub = null
            exportingTranslatedEpub = false
        } else if (uri == null) {
            pendingTranslatedEpub = null
            exportingTranslatedEpub = false
            translatedEpubStatus = "Exportación cancelada."
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) scope.launch {
            backupStatus = "Preparando copia de seguridad…" 
            backupError = null
            runCatching {
                withContext(Dispatchers.IO) {
                    val allBooks = dao.getAllDocuments()
                    val allProgress = dao.getAllProgress()
                    val allBookmarks = dao.getAllBookmarks()
                    val archiveNames = allBooks.associate { book ->
                        val source = File(book.localPath)
                        require(source.isFile) { "Falta el archivo de: ${book.title}. No se creó una copia incompleta." }
                        book.id to ("books/" + book.id + "_" + source.name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100))
                    }
                    val manifest = JSONObject().put("format", "KronosReadBackup").put("version", 1).put("createdAt", System.currentTimeMillis())
                    val docs = JSONArray()
                    allBooks.forEach { book -> docs.put(JSONObject().put("id", book.id).put("title", book.title).put("author", book.author).put("archivePath", archiveNames.getValue(book.id)).put("importedAt", book.importedAt).put("isFavorite", book.isFavorite).put("collectionName", book.collectionName).put("readingStatus", book.readingStatus).put("lastOpenedAt", book.lastOpenedAt)) }
                    val progress = JSONArray()
                    allProgress.forEach { item -> progress.put(JSONObject().put("documentId", item.documentId).put("position", item.position).put("updatedAt", item.updatedAt)) }
                    val marks = JSONArray()
                    allBookmarks.forEach { item -> marks.put(JSONObject().put("id", item.id).put("documentId", item.documentId).put("position", item.position).put("label", item.label).put("createdAt", item.createdAt)) }
                    manifest.put("documents", docs).put("progress", progress).put("bookmarks", marks)
                    context.contentResolver.openOutputStream(uri)?.use { raw ->
                        ZipOutputStream(raw.buffered()).use { zip ->
                            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifest.toString(2).toByteArray(Charsets.UTF_8)); zip.closeEntry()
                            allBooks.forEach { book -> zip.putNextEntry(ZipEntry(archiveNames.getValue(book.id))); File(book.localPath).inputStream().buffered().use { it.copyTo(zip) }; zip.closeEntry() }
                        }
                    } ?: error("Android no permitió crear el archivo de copia.")
                    allBooks.size
                }
            }.onSuccess { count -> backupStatus = "Copia exportada correctamente: $count libro(s), progreso y marcadores." }
             .onFailure { backupError = it.message ?: "No se pudo crear la copia de seguridad."; backupStatus = null }
        }
    }
    val exportRulesJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(FilterRuleExchangeCodec.encodeJson(savedFilterRules))
                } ?: error("Android no permitió guardar el JSON.")
            } }.onSuccess { processingStatus = "Reglas exportadas a JSON." }
                .onFailure { filterRuleError = it.message ?: "No se pudo exportar JSON." }
        }
    }
    val exportRulesCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(FilterRuleExchangeCodec.encodeCsv(savedFilterRules))
                } ?: error("Android no permitió guardar el CSV.")
            } }.onSuccess { processingStatus = "Reglas exportadas a CSV." }
                .onFailure { filterRuleError = it.message ?: "No se pudo exportar CSV." }
        }
    }
    val importRulesJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("Android no permitió leer el JSON.")
                FilterRuleExchangeCodec.decodeJson(raw, savedFilterRules)
            } }.onSuccess { pendingRuleImport = it; filterRuleError = null }
                .onFailure { filterRuleError = it.message ?: "No se pudo validar JSON." }
        }
    }
    val importRulesCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("Android no permitió leer el CSV.")
                FilterRuleExchangeCodec.decodeCsv(raw, savedFilterRules)
            } }.onSuccess { pendingRuleImport = it; filterRuleError = null }
                .onFailure { filterRuleError = it.message ?: "No se pudo validar CSV." }
        }
    }
    val restoreBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            backupStatus = "Restaurando copia de seguridad…"
            backupError = null
            val installedFiles = mutableListOf<File>()
            runCatching {
                val restored = withContext(Dispatchers.IO) {
                    val tempZip = File(context.cacheDir, "kronos-backup-${UUID.randomUUID()}.zip")
                    val stageDir = File(context.cacheDir, "kronos-restore-${UUID.randomUUID()}")
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            tempZip.outputStream().buffered().use { output ->
                                val buffer = ByteArray(8192)
                                var total = 0L
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    total += read
                                    require(total <= 1024L * 1024L * 1024L) { "La copia supera el límite de 1 GB." }
                                    output.write(buffer, 0, read)
                                }
                            }
                        } ?: error("Android no permitió leer el archivo de copia.")
                        stageDir.mkdirs()
                        ZipFile(tempZip).use { zip ->
                            val manifestEntry = zip.getEntry("manifest.json") ?: error("La copia no contiene manifest.json.")
                            require(manifestEntry.size in 1..(5L * 1024L * 1024L)) { "El manifiesto no es válido o es demasiado grande." }
                            val manifestText = zip.getInputStream(manifestEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                            val manifest = JSONObject(manifestText)
                            require(manifest.optString("format") == "KronosReadBackup" && manifest.optInt("version") == 1) {
                                "El formato de copia no es compatible."
                            }
                            val docsJson = manifest.optJSONArray("documents") ?: error("La copia no contiene la lista de libros.")
                            require(docsJson.length() in 0..1000) { "La copia supera el límite de 1000 libros." }
                            val documents = mutableListOf<DocumentEntity>()
                            val validIds = mutableSetOf<String>()
                            var totalExtracted = 0L
                            val libraryDir = File(context.filesDir, "library").apply { mkdirs() }
                            for (index in 0 until docsJson.length()) {
                                val item = docsJson.getJSONObject(index)
                                val id = item.getString("id")
                                require(id.matches(Regex("[A-Za-z0-9_-]{1,100}")) && validIds.add(id)) { "La copia contiene un identificador de libro inválido o repetido." }
                                val archivePath = item.getString("archivePath")
                                require(archivePath.startsWith("books/") && !archivePath.contains("..") &&
                                    !archivePath.contains('\\') && archivePath.count { it == '/' } == 1 &&
                                    archivePath.substringAfter("books/").startsWith("${id}_")) {
                                    "La copia contiene una ruta de archivo no permitida."
                                }
                                val entry = zip.getEntry(archivePath) ?: error("Falta un archivo de libro en la copia.")
                                require(!entry.isDirectory && entry.size in 1..(512L * 1024L * 1024L)) { "Un libro supera el límite permitido o está vacío." }
                                val originalName = archivePath.substringAfter("books/").substringAfter("${id}_")
                                val safeName = originalName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100)
                                val extension = safeName.substringAfterLast('.', "").lowercase()
                                require(extension in setOf("txt", "epub", "pdf", "docx")) { "La copia contiene un formato de libro no compatible." }
                                val stagedFile = File(stageDir, "${id}.${extension}")
                                zip.getInputStream(entry).use { input ->
                                    stagedFile.outputStream().buffered().use { output ->
                                        val buffer = ByteArray(8192)
                                        while (true) {
                                            val read = input.read(buffer)
                                            if (read < 0) break
                                            totalExtracted += read
                                            require(totalExtracted <= 1024L * 1024L * 1024L) { "El contenido extraído supera 1 GB." }
                                            output.write(buffer, 0, read)
                                        }
                                    }
                                }
                                val target = File(libraryDir, "${id}_restore_${UUID.randomUUID()}_${safeName}")
                                if (!stagedFile.renameTo(target)) stagedFile.copyTo(target, overwrite = true)
                                installedFiles.add(target)
                                documents.add(DocumentEntity(
                                    id = id,
                                    title = item.optString("title").ifBlank { safeName },
                                    localPath = target.absolutePath,
                                    importedAt = item.optLong("importedAt", System.currentTimeMillis()),
                                    isFavorite = item.optBoolean("isFavorite", false),
                                    collectionName = item.optString("collectionName"),
                                    readingStatus = item.optString("readingStatus", "Pendiente"),
                                    lastOpenedAt = item.optLong("lastOpenedAt", 0L),
                                    author = item.optString("author")
                                ))
                            }
                            val progress = mutableListOf<ReadingProgressEntity>()
                            val progressJson = manifest.optJSONArray("progress") ?: JSONArray()
                            for (index in 0 until progressJson.length()) {
                                val item = progressJson.getJSONObject(index)
                                val id = item.optString("documentId")
                                val position = item.optInt("position", -1)
                                if (id in validIds && position >= 0) progress.add(ReadingProgressEntity(id, position, item.optLong("updatedAt", System.currentTimeMillis())))
                            }
                            val bookmarks = mutableListOf<BookmarkEntity>()
                            val bookmarksJson = manifest.optJSONArray("bookmarks") ?: JSONArray()
                            for (index in 0 until bookmarksJson.length()) {
                                val item = bookmarksJson.getJSONObject(index)
                                val id = item.optString("documentId")
                                val position = item.optInt("position", -1)
                                if (id in validIds && position >= 0) {
                                    bookmarks.add(BookmarkEntity(
                                        id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                                        documentId = id,
                                        position = position,
                                        label = item.optString("label"),
                                        createdAt = item.optLong("createdAt", System.currentTimeMillis())
                                    ))
                                }
                            }
                            Triple(documents, progress, bookmarks)
                        }
                    } finally {
                        tempZip.delete()
                        stageDir.deleteRecursively()
                    }
                }
                dao.restoreBackup(restored.first, restored.second, restored.third)
                backupStatus = "Copia restaurada: ${restored.first.size} libro(s), progreso y marcadores."
            }.onFailure {
                installedFiles.forEach { file -> file.delete() }
                backupStatus = null
                backupError = it.message ?: "No se pudo restaurar la copia de seguridad."
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching {
                val name = queryDisplayName(context, uri) ?: "Documento.txt"
                require(name.substringAfterLast('.', "").lowercase() in setOf("txt", "epub", "pdf", "docx")) { "Formato no compatible. Importa TXT, EPUB, PDF o DOCX." }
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


    if (pendingIncoming != null) {
        AlertDialog(
            onDismissRequest = { if (!isAddingIncoming) { pendingIncoming = null; onIncomingConsumed() } },
            title = { Text("Añadir a KronosRead") },
            text = { Text(if (isAddingIncoming) "Agregando el archivo a tu biblioteca…" else "Abrir lo guardará y entrará al lector. Agregar lo guardará sin abrir el lector y volverá a la aplicación anterior.") },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingIncoming ?: return@TextButton
                    pendingIncoming = null
                    onIncomingConsumed()
                    scope.launch {
                        runCatching {
                            val name = queryDisplayName(context, uri) ?: "Libro"
                            val ext = name.substringAfterLast('.', "").lowercase()
                            require(ext in setOf("txt", "epub", "pdf", "docx")) { "Formato no compatible: usa TXT, EPUB, PDF o DOCX." }
                            val safeName = name.substringAfterLast('/').take(100)
                            val target = File(context.filesDir, "library/${UUID.randomUUID()}-${safeName}")
                            target.parentFile?.mkdirs()
                            withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)?.use { input ->
                                    target.outputStream().use(input::copyTo)
                                } ?: error("No se pudo leer el archivo compartido.")
                            }
                            val entity = DocumentEntity(UUID.randomUUID().toString(), safeName, target.absolutePath, System.currentTimeMillis())
                            dao.insertDocument(entity)
                            entity
                        }.onSuccess { entity ->
                            selected = entity
                            isLoadingContent = true
                            contentLoadError = null
                            val loaded = runCatching { extractBookContent(context, File(entity.localPath)) }
                            readerTextLayout = null
                            loaded.onSuccess {
                                content = it.text
                                epubChapters = it.chapters
                                pdfUseVisualReader = it.usePdfRenderer
                            }.onFailure {
                                content = ""
                                epubChapters = emptyList()
                                pdfUseVisualReader = false
                                contentLoadError = it.message ?: "No se pudo extraer el texto del documento."
                            }
                            isLoadingContent = false
                        }.onFailure { importError = it.message ?: "No se pudo importar el archivo." }
                    }
                }) { Text("Abrir") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        enabled = !isAddingIncoming,
                        onClick = {
                            val uri = pendingIncoming ?: return@TextButton
                            isAddingIncoming = true
                            scope.launch {
                                runCatching {
                                    val name = queryDisplayName(context, uri) ?: "Libro"
                                    val ext = name.substringAfterLast('.', "").lowercase()
                                    require(ext in setOf("txt", "epub", "pdf", "docx")) { "Formato no compatible: usa TXT, EPUB, PDF o DOCX." }
                                    val safeName = name.substringAfterLast('/').take(100)
                                    val target = File(context.filesDir, "library/${UUID.randomUUID()}-${safeName}")
                                    target.parentFile?.mkdirs()
                                    withContext(Dispatchers.IO) {
                                        context.contentResolver.openInputStream(uri)?.use { input ->
                                            target.outputStream().use(input::copyTo)
                                        } ?: error("No se pudo leer el archivo compartido.")
                                    }
                                    dao.insertDocument(DocumentEntity(UUID.randomUUID().toString(), safeName, target.absolutePath, System.currentTimeMillis()))
                                }.onSuccess {
                                    pendingIncoming = null
                                    onIncomingConsumed()
                                    // Return to the app that shared/opened the file. The imported copy
                                    // is already persisted in Room and the private library directory.
                                    (context as? ComponentActivity)?.finish()
                                }.onFailure {
                                    isAddingIncoming = false
                                    importError = it.message ?: "No se pudo agregar el archivo."
                                }
                            }
                        }
                    ) { Text(if (isAddingIncoming) "Agregando…" else "Agregar en segundo plano") }
                    TextButton(onClick = { pendingIncoming = null; onIncomingConsumed() }) { Text("Cancelar") }
                }
            }
        )
    }
    if (importError != null) {
        AlertDialog(onDismissRequest = { importError = null }, title = { Text("No se pudo importar") },
            text = { Text(importError.orEmpty()) }, confirmButton = { TextButton(onClick = { importError = null }) { Text("Aceptar") } })
    }

    val appColors = when (readerTheme) {
        "Noche" -> darkColorScheme(
            primary = Color(0xFFD7B9D8), secondary = Color(0xFFC6AFC8),
            surface = Color(0xFF201C24), background = Color(0xFF17141A),
            onSurface = Color(0xFFEDE7EF)
        )
        "Sepia" -> lightColorScheme(
            primary = Color(0xFF765B3D), secondary = Color(0xFF947653),
            surface = Color(0xFFF4E9D5), background = Color(0xFFEDE0C8),
            onSurface = Color(0xFF382B1D)
        )
        "Papel" -> lightColorScheme(
            primary = Color(0xFF5D5548), secondary = Color(0xFF817765),
            surface = Color(0xFFFFFDF5), background = Color(0xFFF6F2E8),
            onSurface = Color(0xFF292721)
        )
        "Alto contraste" -> lightColorScheme(
            primary = Color(0xFF000000), secondary = Color(0xFF222222),
            surface = Color(0xFFFFFFFF), background = Color(0xFFFFFFFF),
            onSurface = Color(0xFF000000), onBackground = Color(0xFF000000)
        )
        else -> lightColorScheme(
            primary = Color(0xFF70566F), secondary = Color(0xFF80677F),
            surface = Color(0xFFFFFBFF), background = Color(0xFFF7F3F8)
        )
    }
    MaterialTheme(colorScheme = appColors) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = selected == null && !immersiveMode,
            drawerContent = {
                ModalDrawerSheet {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("KronosRead", style = MaterialTheme.typography.headlineSmall)
                        Text("Kronos Empire · Lector offline", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                    NavigationDrawerItem(label = { Text("Mi biblioteca") }, selected = selected == null && !showWebImport,
                        onClick = { scope.launch { drawerState.close() }; selected = null; showWebImport = false },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding))
                    NavigationDrawerItem(label = { Text("Importar desde la web") }, selected = selected == null && showWebImport,
                        onClick = { scope.launch { drawerState.close() }; selected = null; showWebImport = true },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding))
                    NavigationDrawerItem(label = { Text("Copia de seguridad") }, selected = false,
                        onClick = { scope.launch { drawerState.close() }; backupLauncher.launch("KronosRead-copia-" + System.currentTimeMillis() + ".zip") },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding))
                    NavigationDrawerItem(label = { Text("Restaurar copia de seguridad") }, selected = false,
                        onClick = { scope.launch { drawerState.close() }; restoreBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding))
                    NavigationDrawerItem(label = { Text("Apariencia y lectura") }, selected = false,
                        onClick = { scope.launch { drawerState.close() }; themeMenuOpen = true },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding))
                    NavigationDrawerItem(label = { Text("Acerca de KronosRead") }, selected = false,
                        onClick = { scope.launch { drawerState.close() }; showAbout = true },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding))
                }
            }
        ) {
        Scaffold(
            topBar = {
                if (selected == null || !immersiveMode) TopAppBar(
                    navigationIcon = { if (!immersiveMode) TextButton(onClick = { scope.launch { drawerState.open() } }) { Text("☰") } },
                    title = {
                        Column {
                            Text(selected?.title ?: "KronosRead", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                            if (selected == null) Text("Tu biblioteca personal", style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    actions = {
                        Box {
                            TextButton(onClick = { themeMenuOpen = true }) { Text("Tema: ${readerTheme}") }
                            DropdownMenu(expanded = themeMenuOpen, onDismissRequest = { themeMenuOpen = false }) {
                                listOf("Claro", "Noche", "Sepia", "Papel", "Alto contraste").forEach { theme ->
                                    DropdownMenuItem(text = { Text(theme) }, onClick = {
                                        readerTheme = theme
                                        preferences.edit().putString("readerTheme", theme).apply()
                                        themeMenuOpen = false
                                    })
                                }
                            }
                        }
                    }
                )
            },
            floatingActionButton = {
                if (selected == null) {
                    ExtendedFloatingActionButton(
                        text = { Text("Añadir libro") },
                        icon = { Text("+") },
                        onClick = { picker.launch(arrayOf("text/plain", "text/*", "application/epub+zip", "application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/octet-stream")) }
                    )
                }
            }
        ) { padding ->
            Surface(Modifier.fillMaxSize().padding(padding)) {
                if (selected == null) {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Lee a tu ritmo", style = MaterialTheme.typography.headlineSmall)
                        Text("Tus libros, siempre a mano y disponibles sin conexión.", style = MaterialTheme.typography.bodyMedium)
                        if (lastReadBook != null && !showWebImport) {
                            OutlinedButton(onClick = { openBook(lastReadBook) }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text("Continuar leyendo", style = MaterialTheme.typography.labelMedium)
                                    Text(lastReadBook.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                }
                            }
                        }
                        if (showWebImport) {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Crear EPUB desde páginas web", style = MaterialTheme.typography.titleSmall)
                                    OutlinedTextField(value = webBookTitle, onValueChange = { webBookTitle = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Título del libro") })
                                    OutlinedTextField(value = webSiteUrl, onValueChange = { webSiteUrl = it; detectedWebUrls = emptyList(); selectedWebUrls = emptySet() }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("URL principal del sitio") })
                                    OutlinedTextField(value = webFirstChapterUrl, onValueChange = { webFirstChapterUrl = it; detectedWebUrls = emptyList(); selectedWebUrls = emptySet() }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("URL del primer capítulo") })
                                    OutlinedTextField(value = webCssSelector, onValueChange = { webCssSelector = it; activeWebProfile = activeWebProfile?.copy(contentSelector = it) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(if (webSelectorMode == "CSS") "Selector CSS del texto" else "Expresión XPath del texto") })
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(selected = webSelectorMode == "CSS", onClick = { webSelectorMode = "CSS"; activeWebProfile = null; preferences.edit().putString("webSelectorMode", "CSS").apply() }, label = { Text("CSS") })
                                        FilterChip(selected = webSelectorMode == "XPath", onClick = { webSelectorMode = "XPath"; activeWebProfile = null; preferences.edit().putString("webSelectorMode", "XPath").apply() }, label = { Text("XPath") })
                                    }
                                    OutlinedTextField(value = webTitleSelector, onValueChange = { webTitleSelector = it; activeWebProfile = activeWebProfile?.copy(titleSelector = it) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Selector CSS del título") })
                                    OutlinedTextField(value = webRemoveSelectors, onValueChange = { value -> webRemoveSelectors = value; activeWebProfile = activeWebProfile?.copy(removeSelectors = value.split(",").map(String::trim).filter(String::isNotBlank)) }, modifier = Modifier.fillMaxWidth(), label = { Text("Selectores CSS para eliminar (separados por comas)") }, minLines = 2)
                                    Text(if (webSelectorMode == "CSS") "Ejemplos: article, main .chapter, #content." else "Ejemplos: //article, //*[@class='chapter'], //main[@id='content'].", style = MaterialTheme.typography.bodySmall)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(enabled = webSiteUrl.startsWith("https://", true), onClick = {
                                            runCatching {
                                                val host = java.net.URI(webSiteUrl.trim()).host ?: error("Dominio no válido.")
                                                val profile = WebSiteProfile(
                                                    id = host.lowercase(), displayName = host, host = host,
                                                    contentSelector = webCssSelector.trim(),
                                                    selectorMode = webSelectorMode,
                                                    titleSelector = webTitleSelector.trim(),
                                                    removeSelectors = webRemoveSelectors.split(",").map(String::trim).filter(String::isNotBlank)
                                                )
                                                webSiteProfileStore.save(profile)
                                                activeWebProfile = profile
                                                webProfileCount = webSiteProfileStore.all().size
                                                webProfileStatus = "Perfil guardado para $host."
                                                webImportError = null
                                            }.onFailure { webImportError = it.message ?: "No se pudo guardar el perfil." }
                                        }) { Text("Guardar perfil del sitio") }
                                        Text("${webProfileCount} perfiles guardados", Modifier.align(androidx.compose.ui.Alignment.CenterVertically), style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (activeWebProfile != null) Text("Perfil activo: ${activeWebProfile?.displayName}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    if (webProfileStatus != null) Text(webProfileStatus.orEmpty(), style = MaterialTheme.typography.bodySmall)
                                    Text("KronosRead seguirá los enlaces de capítulo siguiente del mismo sitio, con un máximo de 100 capítulos.", style = MaterialTheme.typography.bodySmall)
                                    OutlinedButton(enabled = webSiteUrl.isNotBlank() && webFirstChapterUrl.isNotBlank() && !isDownloadingWeb, modifier = Modifier.fillMaxWidth(), onClick = {
                                        scope.launch {
                                            isDownloadingWeb = true
                                            webImportError = null
                                            webImportStatus = "Detectando capítulos…"
                                            detectedWebUrls = emptyList()
                                            selectedWebUrls = emptySet()
                                            try {
                                                detectedWebUrls = WebBookImporter().discoverChapterUrls(webSiteUrl, webFirstChapterUrl, onProgress = { message -> scope.launch { webImportStatus = message } }, profile = activeWebProfile)
                                                selectedWebUrls = detectedWebUrls.toSet()
                                                webImportStatus = "Se detectaron ${detectedWebUrls.size} capítulos. Revisa la vista previa."
                                            } catch (error: Throwable) {
                                                webImportError = error.message ?: "No se pudieron detectar capítulos."
                                            } finally {
                                                isDownloadingWeb = false
                                            }
                                        }
                                    }) { Text("Detectar capítulos") }
                                    if (detectedWebUrls.isNotEmpty()) {
                                        Text("Capítulos detectados · ${selectedWebUrls.size}/${detectedWebUrls.size} seleccionados", style = MaterialTheme.typography.labelLarge)
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TextButton(onClick = { selectedWebUrls = detectedWebUrls.toSet() }) { Text("Todos") }
                                            TextButton(onClick = { selectedWebUrls = emptySet() }) { Text("Ninguno") }
                                            TextButton(onClick = { selectedWebUrls = detectedWebUrls.filterNot { it in selectedWebUrls }.toSet() }) { Text("Invertir") }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            detectedWebUrls.forEachIndexed { index, chapterUrl ->
                                                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                                    Checkbox(
                                                        checked = chapterUrl in selectedWebUrls,
                                                        onCheckedChange = { checked ->
                                                            selectedWebUrls = if (checked) selectedWebUrls + chapterUrl else selectedWebUrls - chapterUrl
                                                        }
                                                    )
                                                    Text(
                                                        text = "${index + 1}. ${chapterUrl.substringAfterLast('/').ifBlank { chapterUrl }}",
                                                        modifier = Modifier.weight(1f),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        maxLines = 2
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Button(enabled = selectedWebUrls.isNotEmpty() && !isDownloadingWeb, modifier = Modifier.fillMaxWidth(), onClick = {
                                        scope.launch {
                                            isDownloadingWeb = true
                                            webImportError = null
                                            webImportStatus = "Descargando capítulos…"
                                            try {
                                                val target = File(context.filesDir, "library/web-${UUID.randomUUID()}.epub")
                                                val chaptersToDownload = orderedSelectedChapterUrls(detectedWebUrls, selectedWebUrls)
                                                val saved = WebBookImporter().downloadAsEpub(webBookTitle, chaptersToDownload, webCssSelector, target, onProgress = { message ->
                                                    scope.launch { webImportStatus = message }
                                                }, selectorMode = webSelectorMode, profile = activeWebProfile)
                                                val title = webBookTitle.ifBlank { "Libro web" }
                                                dao.insertDocument(DocumentEntity(UUID.randomUUID().toString(), title, saved.absolutePath, System.currentTimeMillis()))
                                                webImportStatus = "EPUB creado y añadido a tu biblioteca."
                                                detectedWebUrls = emptyList()
                                                selectedWebUrls = emptySet()
                                            } catch (error: Throwable) {
                                                webImportError = error.message ?: "No se pudo importar el contenido web."
                                            } finally {
                                                isDownloadingWeb = false
                                            }
                                        }
                                    }) {
                                        if (isDownloadingWeb) CircularProgressIndicator(Modifier.size(18.dp)) else Text("Descargar y crear EPUB")
                                    }
                                    if (webImportStatus != null) Text(webImportStatus.orEmpty(), style = MaterialTheme.typography.bodySmall)
                                    if (webImportError != null) Text(webImportError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("Mi biblioteca", style = MaterialTheme.typography.titleLarge)
                            Text("${books.size} libros", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        if (backupStatus != null) Text(backupStatus.orEmpty(), style = MaterialTheme.typography.bodySmall)
                        if (backupError != null) Text(backupError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        Text("${books.count { it.localPath.substringAfterLast('.', "").equals("epub", true) }} EPUB  ·  ${books.count { it.localPath.substringAfterLast('.', "").equals("pdf", true) }} PDF  ·  ${books.count { it.localPath.substringAfterLast('.', "").equals("txt", true) }} TXT  ·  ${books.count { it.localPath.substringAfterLast('.', "").equals("docx", true) }} DOCX", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(value = libraryQuery, onValueChange = { libraryQuery = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Buscar por título") })
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Todos", "EPUB", "PDF", "TXT", "DOCX").forEach { type ->
                                FilterChip(selected = libraryFilter == type, onClick = { libraryFilter = type }, label = { Text(type) })
                            }
                            FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly }, label = { Text("★ Favoritos") })
                        }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Todos", "Pendiente", "Leyendo", "Terminado").forEach { status ->
                                FilterChip(selected = statusFilter == status, onClick = { statusFilter = status }, label = { Text(status) })
                            }
                        }
                        val collections = books.map { it.collectionName }.filter { it.isNotBlank() }.distinct().sorted()
                        if (collections.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = collectionFilter == "Todas", onClick = { collectionFilter = "Todas" }, label = { Text("Todas las colecciones") })
                                collections.forEach { collection ->
                                    FilterChip(selected = collectionFilter == collection, onClick = { collectionFilter = collection }, label = { Text(collection) })
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("${visibleBooks.size} resultado(s)", style = MaterialTheme.typography.labelMedium)
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Box {
                                    TextButton(onClick = { sortMenuOpen = true }) { Text("Ordenar") }
                                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                        listOf("Última lectura", "Fecha añadida", "Nombre A-Z").forEach { mode ->
                                            DropdownMenuItem(text = { Text(mode) }, onClick = { sortMode = mode; sortMenuOpen = false })
                                        }
                                    }
                                }
                                TextButton(onClick = { gridMode = !gridMode }) { Text(if (gridMode) "☰ Lista" else "▦ Cuadrícula") }
                            }
                        }
                        if (books.isEmpty()) Text("Tu biblioteca está vacía. Importa un EPUB, PDF o TXT para empezar a leer.")
                        else if (visibleBooks.isEmpty()) Text("No hay libros que coincidan con la búsqueda o el tipo seleccionado.")

                        if (!gridMode) {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(visibleBooks, key = { it.id }) { book ->
                                    LibraryBookCard(book, onOpen = { openBook(book) }, onFavorite = { scope.launch { dao.updateDocument(book.copy(isFavorite = !book.isFavorite)) } },
                                        onStatus = { status -> scope.launch { dao.updateDocument(book.copy(readingStatus = status)) } },
                                        onCollection = { editingBook = book; editCollection = book.collectionName },
                                        onEditMetadata = { editingMetadataBook = book; editBookTitle = book.title; editBookAuthor = book.author }, onRemove = { scope.launch { dao.deleteBookmarks(book.id); dao.deleteProgress(book.id); dao.deleteDocument(book.id); withContext(Dispatchers.IO) { File(book.localPath).delete() } } })
                                }
                            }
                        } else {
                            LazyVerticalGrid(columns = GridCells.Fixed(2), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(visibleBooks, key = { it.id }) { book ->
                                    LibraryBookCard(book, onOpen = { openBook(book) }, onFavorite = { scope.launch { dao.updateDocument(book.copy(isFavorite = !book.isFavorite)) } },
                                        onStatus = { status -> scope.launch { dao.updateDocument(book.copy(readingStatus = status)) } },
                                        onCollection = { editingBook = book; editCollection = book.collectionName }, onEditMetadata = { editingMetadataBook = book; editBookTitle = book.title; editBookAuthor = book.author }, onRemove = { scope.launch { dao.deleteBookmarks(book.id); dao.deleteProgress(book.id); dao.deleteDocument(book.id); withContext(Dispatchers.IO) { File(book.localPath).delete() } } })
                                }
                            }
                        }
                        Text("Kronos Empire · Versión 0.32.0", style = MaterialTheme.typography.labelSmall)
                        if (editingMetadataBook != null) {
                            AlertDialog(
                                onDismissRequest = { editingMetadataBook = null },
                                title = { Text("Datos del libro") },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(value = editBookTitle, onValueChange = { editBookTitle = it }, singleLine = true, label = { Text("Título") })
                                        OutlinedTextField(value = editBookAuthor, onValueChange = { editBookAuthor = it }, singleLine = true, label = { Text("Autor (opcional)") })
                                        Text("Estos datos solo cambian cómo aparece el libro en tu biblioteca; el archivo original no se modifica.", style = MaterialTheme.typography.bodySmall)
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        val book = editingMetadataBook
                                        if (book != null && editBookTitle.isNotBlank()) scope.launch {
                                            dao.updateDocument(book.copy(title = editBookTitle.trim(), author = editBookAuthor.trim()))
                                        }
                                        editingMetadataBook = null
                                    }) { Text("Guardar") }
                                },
                                dismissButton = { TextButton(onClick = { editingMetadataBook = null }) { Text("Cancelar") } }
                            )
                        }
                        if (editingBook != null) {
                            AlertDialog(
                                onDismissRequest = { editingBook = null },
                                title = { Text("Colección") },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Agrupa este libro con otros. Deja el campo vacío para quitar la colección.")
                                        OutlinedTextField(value = editCollection, onValueChange = { editCollection = it }, singleLine = true, label = { Text("Nombre de colección") })
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        val book = editingBook
                                        if (book != null) scope.launch { dao.updateDocument(book.copy(collectionName = editCollection.trim())) }
                                        editingBook = null
                                    }) { Text("Guardar") }
                                },
                                dismissButton = { TextButton(onClick = { editingBook = null }) { Text("Cancelar") } }
                            )
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { selected = null }) { Text("Biblioteca") }
                            if (epubChapters.size > 1) {
                                Box {
                                    TextButton(onClick = { chapterMenuOpen = true }) { Text("Capítulos ▾") }
                                    DropdownMenu(expanded = chapterMenuOpen, onDismissRequest = { chapterMenuOpen = false }) {
                                        var chapterStart = 0
                                        epubChapters.forEachIndexed { index, chapter ->
                                            val targetOffset = chapterStart
                                            chapterStart += chapter.text.length + 2
                                            DropdownMenuItem(
                                                text = { Text("${index + 1}. ${chapter.title}", maxLines = 1) },
                                                onClick = {
                                                    chapterMenuOpen = false
                                                    selectedChapterIndex = index
                                                    translationGeneration++
                                                    translatedContent = null
                                                    translationError = null
                                                    showBilingualTranslation = false
                                                    val layout = readerTextLayout
                                                    if (layout != null && content.isNotEmpty()) {
                                                        val safeOffset = targetOffset.coerceIn(0, content.length - 1)
                                                        val line = layout.getLineForOffset(safeOffset)
                                                        scope.launch {
                                                            scrollState.animateScrollTo(layout.getLineTop(line).toInt().coerceAtLeast(0))
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            Button(onClick = {
                                selected?.let { book -> scope.launch {
                                    dao.saveProgress(ReadingProgressEntity(book.id, scrollState.value, System.currentTimeMillis()))
                                } }
                            }) { Text("Guardar progreso") }
                            Button(onClick = {
                                selected?.let { book -> scope.launch {
                                    val isPdf = pdfUseVisualReader
                                    dao.insertBookmark(BookmarkEntity(UUID.randomUUID().toString(), book.id,
                                        if (isPdf) pdfCurrentPage else scrollState.value,
                                        "Marcador ${bookmarks.size + 1}", System.currentTimeMillis()))
                                } }
                            }) { Text("Marcar") }
                            TextButton(onClick = { immersiveMode = !immersiveMode }) {
                                Text(if (immersiveMode) "Salir inmersivo" else "Inmersivo")
                            }
                            if (!immersiveMode) {
                                TextButton(onClick = { showReaderTools = !showReaderTools }) { Text(if (showReaderTools) "Ocultar herramientas" else "Herramientas") }
                                TextButton(onClick = { showBookmarks = !showBookmarks }) { Text(if (showBookmarks) "Ocultar marcadores" else "Marcadores") }
                            }
                        }
                        if (showReaderTools && !immersiveMode) {
                        OutlinedTextField(value = searchQuery, onValueChange = { searchQuery = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Buscar en este libro") })
                        if (searchQuery.isNotBlank()) {
                            val hits = Regex(Regex.escape(searchQuery), RegexOption.IGNORE_CASE).findAll(content).count()
                            Text("$hits coincidencia(s)", style = MaterialTheme.typography.labelSmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("Tamaño ${fontSize.toInt()} sp")
                            TextButton(onClick = {
                                fontSize = (fontSize - 1f).coerceAtLeast(12f)
                                preferences.edit().putFloat("fontSize", fontSize).apply()
                            }) { Text("A−") }
                            TextButton(onClick = {
                                fontSize = (fontSize + 1f).coerceAtMost(32f)
                                preferences.edit().putFloat("fontSize", fontSize).apply()
                            }) { Text("A+") }
                        }
                        Text("Interlineado: ${lineSpacing}×", style = MaterialTheme.typography.labelMedium)
                        Text("Luz cálida: ${(warmLightIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                        Slider(value = warmLightIntensity, onValueChange = {
                            warmLightIntensity = it
                            preferences.edit().putFloat("warmLightIntensity", it).apply()
                        }, valueRange = 0f..0.4f, steps = 7)
                        Slider(value = lineSpacing, onValueChange = {
                            lineSpacing = it
                            preferences.edit().putFloat("lineSpacing", it).apply()
                        }, valueRange = 1.2f..2.0f, steps = 7)
                        Text("Alineación del texto", style = MaterialTheme.typography.labelMedium)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Izquierda", "Justificado", "Centrado").forEach { alignment ->
                                FilterChip(selected = textAlignment == alignment, onClick = {
                                    textAlignment = alignment
                                    preferences.edit().putString("textAlignment", alignment).apply()
                                }, label = { Text(alignment) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = sourceLanguage,
                                onValueChange = { sourceLanguage = it.trim().take(12) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("Origen (en)") },
                                enabled = !isTranslating && !exportingTranslatedEpub
                            )
                            OutlinedTextField(
                                value = targetLanguage,
                                onValueChange = { targetLanguage = it.trim().take(12) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("Destino (es)") },
                                enabled = !isTranslating && !exportingTranslatedEpub
                            )
                        }
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        translationGeneration++
                                        val requestGeneration = translationGeneration
                                        isTranslating = true
                                        translationError = null
                                        translatedContent = null
                                        val chapter = epubChapters.getOrNull(selectedChapterIndex)
                                        val textToTranslate = chapter?.text?.takeIf { it.isNotBlank() } ?: content
                                        runCatching {
                                            CachedTranslationProvider(context).translate(textToTranslate, sourceLanguage, targetLanguage)
                                        }.onSuccess {
                                            if (requestGeneration == translationGeneration) translatedContent = it
                                        }.onFailure {
                                            if (requestGeneration == translationGeneration) translationError = it.message ?: "No se pudo traducir el texto."
                                        }
                                        isTranslating = false
                                    }
                                },
                                enabled = content.isNotBlank() && !isTranslating && !exportingTranslatedEpub
                            ) { Text(if (epubChapters.isNotEmpty()) "Traducir capítulo" else "Traducir libro") }
                            if (isTranslating) {
                                CircularProgressIndicator(Modifier.size(20.dp).padding(start = 6.dp))
                                Text("Preparando modelo o traduciendo…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text(
                            "La primera vez se descarga el modelo de idioma; después puedes traducir sin conexión.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (translationError != null) {
                            Text(translationError.orEmpty(), color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (translatedContent != null) {
                            Card(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(if (epubChapters.isNotEmpty()) "Traducción · ${epubChapters.getOrNull(selectedChapterIndex)?.title ?: "Capítulo"}" else "Traducción del libro", style = MaterialTheme.typography.titleSmall)
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Text("Mostrar original y traducción", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                        Switch(
                                            checked = showBilingualTranslation,
                                            onCheckedChange = { showBilingualTranslation = it }
                                        )
                                    }
                                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (showBilingualTranslation) {
                                            Text("Original", style = MaterialTheme.typography.labelLarge)
                                            Text(epubChapters.getOrNull(selectedChapterIndex)?.text ?: content)
                                            HorizontalDivider()
                                            Text("Traducción", style = MaterialTheme.typography.labelLarge)
                                        }
                                        Text(translatedContent.orEmpty())
                                    }
                                }
                            }
                        }
                        if (selected?.localPath?.substringAfterLast('.', "").equals("epub", ignoreCase = true) && epubChapters.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    val book = selected
                                    if (book != null) scope.launch {
                                        exportingTranslatedEpub = true
                                        translatedEpubError = null
                                        translatedEpubStatus = "Preparando traducción de ${epubChapters.size} capítulos…"
                                        runCatching {
                                            require(epubChapters.sumOf { it.text.length.toLong() } <= 10_000_000L) {
                                                "El libro supera el límite de texto de 10 millones de caracteres para la exportación segura."
                                            }
                                            val provider = CachedTranslationProvider(context)
                                            val translated = linkedMapOf<String, String>()
                                            epubChapters.forEachIndexed { index, chapter ->
                                                require(chapter.sourcePath.isNotBlank()) { "No se pudo identificar la ruta de un capítulo." }
                                                translatedEpubStatus = "Traduciendo capítulo ${index + 1} de ${epubChapters.size}…"
                                                translated[chapter.sourcePath] = provider.translate(chapter.text, sourceLanguage, targetLanguage)
                                            }
                                            require(translated.size == epubChapters.size) { "No se tradujeron todos los capítulos." }
                                            pendingTranslatedEpub = PendingEpubExport(
                                                book.localPath, book.title, translated, targetLanguage
                                            )
                                            translatedEpubLauncher.launch(
                                                book.title.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80) + "-traducido.epub"
                                            )
                                        }.onFailure { error ->
                                            translatedEpubError = error.message ?: "No se pudo traducir el EPUB."
                                            translatedEpubStatus = null
                                            exportingTranslatedEpub = false
                                        }
                                    }
                                },
                                enabled = !exportingTranslatedEpub && !isTranslating
                            ) {
                                if (exportingTranslatedEpub) CircularProgressIndicator(Modifier.size(18.dp))
                                else Text("Traducir y exportar EPUB completo")
                            }
                            translatedEpubStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            translatedEpubError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                            Text(
                                "Se traducirán todos los capítulos. El EPUB conservará su índice, estilos, imágenes y demás recursos.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Lectura en voz alta", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (speechReady) "Motor de voz del dispositivo disponible" else "Preparando motor de voz de Android…",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = speechReady && readerAnnotatedText.text.isNotBlank() && !isSpeaking,
                                        onClick = {
                                            speechError = null
                                            speechController.speak(readerSpeechText, sourceLanguage)
                                        }
                                    ) { Text(if (speechPosition > 0 && speechPosition < content.length) "Reiniciar" else "Leer") }
                                    OutlinedButton(enabled = isSpeaking, onClick = { speechController.pause() }) { Text("Pausar") }
                                    OutlinedButton(
                                        enabled = speechReady && !isSpeaking && speechPosition > 0 && speechPosition < content.length,
                                        onClick = { speechController.resume() }
                                    ) { Text("Continuar") }
                                    OutlinedButton(
                                        enabled = isSpeaking || speechPosition > 0,
                                        onClick = { speechController.stop() }
                                    ) { Text("Detener") }
                                }
                                Text("Velocidad: " + speechRate.toString() + "×")
                                Slider(value = speechRate, onValueChange = { speechRate = it }, valueRange = 0.5f..2.0f)
                                Text("Tono: " + speechPitch.toString())
                                Slider(value = speechPitch, onValueChange = { speechPitch = it }, valueRange = 0.7f..1.5f)
                                Divider()
                                Text("Temporizador de sueño", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (sleepTimerActive) "La lectura se detendrá en ${sleepTimerMinutes} minutos."
                                    else "Detener automáticamente la voz después del tiempo elegido.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(15, 30, 45, 60).forEach { minutes ->
                                        OutlinedButton(
                                            enabled = speechReady,
                                            onClick = {
                                                sleepTimerJob?.cancel()
                                                sleepTimerMinutes = minutes
                                                sleepTimerActive = true
                                                sleepTimerJob = scope.launch {
                                                    delay(minutes * 60_000L)
                                                    speechController.stop()
                                                    sleepTimerActive = false
                                                    sleepTimerMinutes = 0
                                                    sleepTimerJob = null
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) { Text("${minutes} min") }
                                    }
                                }
                                if (sleepTimerActive) {
                                    TextButton(onClick = {
                                        sleepTimerJob?.cancel()
                                        sleepTimerJob = null
                                        sleepTimerActive = false
                                        sleepTimerMinutes = 0
                                    }) { Text("Cancelar temporizador") }
                                }
                                if (speechError != null) {
                                    Text(speechError.orEmpty(), color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        OutlinedButton(onClick = { showProcessing = !showProcessing }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (showProcessing) "Cerrar herramientas de texto" else "Limpieza y sustitución de texto")
                        }
                        if (showProcessing) {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Procesar una copia en memoria", style = MaterialTheme.typography.titleSmall)
                                    Text("El archivo original no se modifica. Puedes restaurarlo o guardar el resultado como un TXT independiente.", style = MaterialTheme.typography.bodySmall)
                                    Text("Limpieza inteligente · vista previa reversible", style = MaterialTheme.typography.titleSmall)
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Checkbox(checked = cleanupDuplicates, onCheckedChange = { cleanupDuplicates = it; cleanupPreview = null })
                                        Text("Duplicados consecutivos")
                                    }
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Checkbox(checked = cleanupPromotions, onCheckedChange = { cleanupPromotions = it; cleanupPreview = null })
                                        Text("Promociones y llamadas a suscribirse")
                                    }
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Checkbox(checked = cleanupNavigation, onCheckedChange = { cleanupNavigation = it; cleanupPreview = null })
                                        Text("Navegación y números de página")
                                    }
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Checkbox(checked = cleanupWatermarks, onCheckedChange = { cleanupWatermarks = it; cleanupPreview = null })
                                        Text("Marcas de agua y avisos de plataforma")
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(enabled = content.isNotBlank(), onClick = {
                                            cleanupPreview = TextProcessingEngine.previewCleanup(
                                                content,
                                                CleanupOptions(cleanupDuplicates, cleanupPromotions, cleanupNavigation, cleanupWatermarks)
                                            )
                                            processingError = null
                                            processingStatus = "Vista previa preparada. Revisa el resultado antes de aplicarlo."
                                        }) { Text("Previsualizar limpieza") }
                                        OutlinedButton(enabled = cleanupPreview != null, onClick = {
                                            cleanupPreview?.let { content = it.cleanedText }
                                            regexPreviewText = null
                                            processingStatus = "Limpieza aplicada. Puedes deshacerla."
                                        }) { Text("Aplicar") }
                                    }
                                    cleanupPreview?.let { preview ->
                                        Text("Elementos detectados: ${preview.totalRemoved} · duplicados: ${preview.removedDuplicates} · promociones: ${preview.removedPromotions} · navegación: ${preview.removedNavigation} · marcas: ${preview.removedWatermarks}", style = MaterialTheme.typography.bodySmall)
                                        Text("Vista previa: " + preview.cleanedText.take(650), style = MaterialTheme.typography.bodySmall)
                                        OutlinedButton(onClick = {
                                            content = preview.originalText
                                            cleanupPreview = null
                                            processingStatus = "Cambios deshechos; texto anterior restaurado."
                                        }) { Text("Deshacer / restaurar texto previo") }
                                    }
                                    Button(enabled = content.isNotBlank(), onClick = {
                                        content = TextProcessingEngine.cleanWebText(content)
                                        cleanupPreview = null
                                        regexPreviewText = null
                                        processingError = null
                                        processingStatus = "Limpieza básica aplicada en memoria."
                                    }) { Text("Limpieza rápida básica") }
                                    OutlinedTextField(value = regexPattern, onValueChange = { regexPattern = it; regexPreviewText = null }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Buscar (expresión regular)") })
                                    OutlinedTextField(value = regexReplacement, onValueChange = { regexReplacement = it; regexPreviewText = null }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Reemplazar por") })
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Checkbox(checked = regexIgnoreCase, onCheckedChange = { regexIgnoreCase = it })
                                        Text("Ignorar mayúsculas y minúsculas")
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(enabled = content.isNotBlank() && regexPattern.isNotBlank(), onClick = {
                                            runCatching { TextProcessingEngine.previewRegex(content, regexPattern, regexReplacement, regexIgnoreCase) }
                                                .onSuccess { regexPreviewText = it.text; regexMatches = it.matches; processingError = null; processingStatus = "Vista previa lista: $regexMatches coincidencia(s)." }
                                                .onFailure { processingError = it.message ?: "Expresión regular no válida." }
                                        }) { Text("Previsualizar") }
                                        OutlinedButton(enabled = regexPreviewText != null, onClick = {
                                            content = regexPreviewText.orEmpty()
                                            regexPreviewText = null
                                            cleanupPreview = null
                                            processingStatus = "Sustitución aplicada."
                                        }) { Text("Aplicar") }
                                    }
                                    if (regexPreviewText != null) Text("Coincidencias: $regexMatches · Vista previa: " + regexPreviewText.orEmpty().take(450), style = MaterialTheme.typography.bodySmall)
                                    Divider()
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        TextButton(onClick = { exportRulesJsonLauncher.launch("kronos-reglas.json") }) { Text("Exportar JSON") }
                                        TextButton(onClick = { exportRulesCsvLauncher.launch("kronos-reglas.csv") }) { Text("Exportar CSV") }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        TextButton(onClick = { importRulesJsonLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("Importar JSON") }
                                        TextButton(onClick = { importRulesCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/*")) }) { Text("Importar CSV") }
                                    }
                                    pendingRuleImport?.let { preview ->
                                        Text("Revisión de importación", style = MaterialTheme.typography.titleSmall)
                                        Text("Nuevas: ${preview.accepted.size} · Duplicadas: ${preview.duplicates.size} · Inválidas: ${preview.invalid.size}", style = MaterialTheme.typography.bodySmall)
                                        preview.duplicates.take(5).forEach { Text("Duplicada: $it", style = MaterialTheme.typography.bodySmall) }
                                        preview.invalid.take(5).forEach { Text("Inválida: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(enabled = preview.accepted.isNotEmpty(), onClick = {
                                                runCatching { preview.accepted.forEach(filterRuleStore::save) }.onSuccess {
                                                    savedFilterRules = filterRuleStore.loadAll()
                                                    pendingRuleImport = null
                                                    processingStatus = "Importadas ${preview.accepted.size} regla(s). No se reemplazaron reglas existentes."
                                                }.onFailure { filterRuleError = it.message ?: "No se pudieron importar las reglas." }
                                            }) { Text("Importar nuevas") }
                                            TextButton(onClick = { pendingRuleImport = null }) { Text("Cancelar") }
                                        }
                                    }
                                    Text("Reglas reutilizables", style = MaterialTheme.typography.titleSmall)
                                    OutlinedTextField(value = filterRuleName, onValueChange = { filterRuleName = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nombre de la regla") })
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Checkbox(checked = filterRuleScopeBookId != null, onCheckedChange = { filterRuleScopeBookId = if (it) selected?.id else null })
                                        Text(if (filterRuleScopeBookId != null) "Solo este libro" else "Global (todos los libros)")
                                    }
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Checkbox(checked = filterRuleIgnoreCase, onCheckedChange = { filterRuleIgnoreCase = it })
                                        Text("Ignorar mayúsculas/minúsculas")
                                    }
                                    Button(enabled = filterRuleName.isNotBlank() && filterPattern.isNotBlank() && (filterRuleScopeBookId == null || filterRuleScopeBookId == selected?.id || editingFilterRuleId != null), onClick = {
                                        val rule = ContextualFilterRule(
                                            id = editingFilterRuleId ?: UUID.randomUUID().toString().replace("-", ""),
                                            name = filterRuleName.trim(),
                                            category = filterCategory,
                                            pattern = filterPattern,
                                            action = filterAction,
                                            replacement = filterReplacement,
                                            ignoreCase = filterRuleIgnoreCase,
                                            scopeBookId = filterRuleScopeBookId
                                        )
                                        runCatching { filterRuleStore.save(rule) }.onSuccess {
                                            savedFilterRules = filterRuleStore.loadAll()
                                            editingFilterRuleId = null
                                            filterRuleError = null
                                            processingStatus = "Regla guardada."
                                        }.onFailure { filterRuleError = it.message ?: "No se pudo guardar la regla." }
                                    }) { Text(if (editingFilterRuleId == null) "Guardar regla" else "Actualizar regla") }
                                    if (editingFilterRuleId != null) {
                                        TextButton(onClick = {
                                            editingFilterRuleId = null
                                            filterRuleName = "Nueva regla"
                                            filterRuleScopeBookId = null
                                            filterRuleIgnoreCase = true
                                        }) { Text("Cancelar edición") }
                                    }
                                    if (filterRuleScopeBookId != null && selected?.id != filterRuleScopeBookId) Text("Abre el libro asociado para cambiar el ámbito de esta regla.", style = MaterialTheme.typography.bodySmall)
                                    filterRuleError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                    savedFilterRules.forEach { rule ->
                                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                            Checkbox(checked = rule.enabled, onCheckedChange = { enabled ->
                                                filterRuleStore.setEnabled(rule.id, enabled)
                                                savedFilterRules = filterRuleStore.loadAll()
                                            })
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(rule.name, style = MaterialTheme.typography.bodyMedium)
                                                Text((if (rule.scopeBookId == null) "Global" else "Solo un libro") + " · " + rule.category, style = MaterialTheme.typography.bodySmall)
                                            }
                                            TextButton(onClick = {
                                                editingFilterRuleId = rule.id
                                                filterRuleName = rule.name
                                                filterCategory = rule.category
                                                filterPattern = rule.pattern
                                                filterAction = rule.action
                                                filterReplacement = rule.replacement
                                                filterRuleScopeBookId = rule.scopeBookId
                                                filterRuleIgnoreCase = rule.ignoreCase
                                                filterPreview = null
                                                filterRuleError = null
                                            }) { Text("Editar") }
                                            TextButton(onClick = {
                                                filterRuleStore.delete(rule.id)
                                                savedFilterRules = filterRuleStore.loadAll()
                                                if (editingFilterRuleId == rule.id) editingFilterRuleId = null
                                            }) { Text("Eliminar") }
                                        }
                                    }
                                    Button(enabled = content.isNotBlank() && savedFilterRules.any { it.enabled && (it.scopeBookId == null || it.scopeBookId == selected?.id) }, onClick = {
                                        runCatching {
                                            ContextualFilterEngine.preview(content, ContextualFilterEngine.rulesForBook(savedFilterRules, selected?.id.orEmpty()))
                                        }.onSuccess {
                                            filterPreview = it
                                            processingError = null
                                            processingStatus = "Vista previa de reglas guardadas lista."
                                        }.onFailure { processingError = it.message ?: "No se pudieron aplicar las reglas." }
                                    }) { Text("Previsualizar reglas guardadas") }
                                    Divider()
                                    Text("Filtros contextuales · vista previa", style = MaterialTheme.typography.titleSmall)
                                    Text("Oculta, elimina o sustituye fragmentos que coincidan con una regla. El original se conserva para deshacer.", style = MaterialTheme.typography.bodySmall)
                                    OutlinedTextField(value = filterCategory, onValueChange = { filterCategory = it; filterPreview = null }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Categoría") })
                                    OutlinedTextField(value = filterPattern, onValueChange = { filterPattern = it; filterPreview = null }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Patrón (expresión regular)") })
                                    if (filterAction == FilterAction.REPLACE) {
                                        OutlinedTextField(value = filterReplacement, onValueChange = { filterReplacement = it; filterPreview = null }, modifier = Modifier.fillMaxWidth(), label = { Text("Texto de sustitución") })
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        FilterChip(selected = filterAction == FilterAction.FOLD, onClick = { filterAction = FilterAction.FOLD; filterPreview = null }, label = { Text("Plegar / desplegar") })
                                        FilterChip(selected = filterAction == FilterAction.DIM, onClick = { filterAction = FilterAction.DIM; filterPreview = null }, label = { Text("Atenuar") })
                                        FilterChip(selected = filterAction == FilterAction.REMOVE, onClick = { filterAction = FilterAction.REMOVE; filterPreview = null }, label = { Text("Eliminar") })
                                        FilterChip(selected = filterAction == FilterAction.REPLACE, onClick = { filterAction = FilterAction.REPLACE; filterPreview = null }, label = { Text("Sustituir") })
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(enabled = content.isNotBlank() && filterPattern.isNotBlank(), onClick = {
                                            runCatching {
                                                ContextualFilterEngine.preview(content, listOf(
                                                    ContextualFilterRule("manual", "Filtro manual", filterCategory, filterPattern, filterAction, filterReplacement)
                                                ))
                                            }.onSuccess {
                                                filterPreview = it
                                                processingError = null
                                                processingStatus = "Vista previa del filtro lista."
                                            }.onFailure {
                                                processingError = it.message ?: "No se pudo aplicar la regla."
                                            }
                                        }) { Text("Previsualizar filtro") }
                                        OutlinedButton(enabled = filterPreview != null, onClick = {
                                            filterPreview?.let {
                                                content = it.filteredText
                                                activeFoldFragments = it.foldedFragments
                                                expandedFoldIds = emptySet()
                                            }
                                            cleanupPreview = null
                                            regexPreviewText = null
                                            processingStatus = "Filtro aplicado. Puedes restaurar el texto anterior."
                                        }) { Text("Aplicar") }
                                    }
                                    filterPreview?.let { preview ->
                                        Text("Coincidencias: \${preview.totalMatches} · Vista previa: " + preview.filteredText.take(450), style = MaterialTheme.typography.bodySmall)
                                        OutlinedButton(onClick = {
                                            content = preview.originalText
                                            activeFoldFragments = emptyList()
                                            expandedFoldIds = emptySet()
                                            filterPreview = null
                                            processingStatus = "Filtro deshecho; texto anterior restaurado."
                                        }) { Text("Deshacer filtro") }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = {
                                            val book = selected
                                            if (book != null) scope.launch {
                                                activeFoldFragments = emptyList()
                                            expandedFoldIds = emptySet()
                                            content = withContext(Dispatchers.IO) {
                                                    val file = File(book.localPath)
                                                    runCatching { when (file.extension.lowercase()) { "epub" -> EpubTextExtractor.extract(file)
                                                        "docx" -> DocxTextExtractor.extract(file); "pdf" -> PdfTextExtractor.extract(context, file); else -> file.readText(Charsets.UTF_8) } }.getOrDefault("")
                                                }
                                                regexPreviewText = null
                                                processingStatus = "Texto original restaurado."
                                            }
                                        }) { Text("Restaurar original") }
                                        Button(enabled = content.isNotBlank(), onClick = {
                                            scope.launch {
                                                try {
                                                    val output = File(context.filesDir, "library/processed-${UUID.randomUUID()}.txt")
                                                    output.parentFile?.mkdirs()
                                                    withContext(Dispatchers.IO) { output.writeText(content, Charsets.UTF_8) }
                                                    val title = (selected?.title ?: "Documento") + " · procesado"
                                                    dao.insertDocument(DocumentEntity(UUID.randomUUID().toString(), title, output.absolutePath, System.currentTimeMillis()))
                                                    processingStatus = "Copia procesada guardada en la biblioteca."
                                                } catch (error: Throwable) { processingError = error.message ?: "No se pudo guardar la copia." }
                                            }
                                        }) { Text("Guardar copia TXT") }
                                    }
                                    if (processingStatus != null) Text(processingStatus.orEmpty(), style = MaterialTheme.typography.bodySmall)
                                    if (processingError != null) Text(processingError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        }
                        if (showBookmarks && !immersiveMode) {
                        Text("Marcadores (${bookmarks.size})", style = MaterialTheme.typography.titleSmall)
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 120.dp)) {
                            items(bookmarks, key = { it.id }) { mark ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    val isPdf = pdfUseVisualReader
                                    Text("${mark.label} · ${if (isPdf) "página" else "posición"} ${if (isPdf) mark.position + 1 else mark.position}",
                                        Modifier.weight(1f).clickable {
                                            if (isPdf) pdfInitialPage = mark.position
                                            else scope.launch { scrollState.scrollTo(mark.position) }
                                        }.padding(6.dp))
                                    Text("Eliminar", Modifier.clickable { scope.launch { dao.deleteBookmark(mark.id) } }.padding(6.dp),
                                        color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when {
                                isLoadingContent -> Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) { Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) { CircularProgressIndicator(); Text("Preparando texto para leer…") } }
                                contentLoadError != null -> Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) { Text(contentLoadError.orEmpty(), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error) }
                                pdfUseVisualReader -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("PDF escaneado: puedes leer las páginas como imágenes o reconocer el texto sin conexión. El OCR usa el modelo latino integrado y admite hasta 250 páginas por operación.", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Button(enabled = !pdfOcrInProgress, onClick = {
                                            val pdfFile = File(selected!!.localPath)
                                            pdfOcrInProgress = true
                                            pdfOcrProgress = "Preparando OCR…"
                                            contentLoadError = null
                                            scope.launch {
                                                val result = runCatching {
                                                    withContext(Dispatchers.IO) {
                                                        PdfOcrExtractor.extract(pdfFile) { done, total ->
                                                            scope.launch { pdfOcrProgress = "Reconociendo página $done de $total…" }
                                                        }
                                                    }
                                                }
                                                result.onSuccess { recognized ->
                                                    if (recognized.isBlank()) {
                                                        pdfOcrProgress = "No se reconoció texto. Puedes volver a intentarlo con un escaneo de mayor contraste."
                                                    } else {
                                                        withContext(Dispatchers.IO) {
                                                            val cache = pdfOcrCacheFile(context, pdfFile)
                                                            cache.parentFile?.mkdirs()
                                                            cache.writeText(recognized, Charsets.UTF_8)
                                                        }
                                                        content = recognized
                                                        pdfUseVisualReader = false
                                                        pdfOcrProgress = "OCR completado y guardado para uso sin conexión."
                                                    }
                                                }.onFailure { error ->
                                                    pdfOcrProgress = error.message ?: "No se pudo reconocer el texto del PDF."
                                                }
                                                pdfOcrInProgress = false
                                            }
                                        }) { Text(if (pdfOcrInProgress) "Reconociendo…" else "Reconocer texto (OCR)") }
                                        if (pdfOcrInProgress) CircularProgressIndicator()
                                        Text(pdfOcrProgress, style = MaterialTheme.typography.bodySmall)
                                    }
                                    PdfReader(File(selected!!.localPath), Modifier.weight(1f).fillMaxWidth(), pdfInitialPage, onPageChanged = { page ->
                                        pdfCurrentPage = page
                                        val book = selected
                                        if (book != null && pdfProgressReady) scope.launch { dao.saveProgress(ReadingProgressEntity(book.id, page, System.currentTimeMillis())) }
                                    })
                                }
                                content.isBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) { Text("No se encontró texto legible en este archivo.", Modifier.padding(24.dp)) }
                                else -> Text(
                                    readerAnnotatedText,
                                    Modifier.fillMaxSize().verticalScroll(scrollState).pointerInput(readerAnnotatedText) {
                                        detectTapGestures { tap ->
                                            val offset = readerTextLayout?.getOffsetForPosition(tap)
                                            if (offset != null) {
                                                val foldId = readerAnnotatedText.getStringAnnotations("kronos-fold", offset, offset).firstOrNull()?.item
                                                if (foldId != null) {
                                                    expandedFoldIds = if (foldId in expandedFoldIds) expandedFoldIds - foldId else expandedFoldIds + foldId
                                                }
                                            }
                                        }
                                    },
                                    onTextLayout = { readerTextLayout = it },
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = fontSize.sp,
                                        lineHeight = (fontSize * lineSpacing).sp,
                                        textAlign = when (textAlignment) {
                                            "Izquierda" -> TextAlign.Start
                                            "Centrado" -> TextAlign.Center
                                            else -> TextAlign.Justify
                                        }
                                    )
                                )
                            }
                            if (warmLightIntensity > 0f) {
                                Box(Modifier.matchParentSize().background(Color(0xFFFFC56B).copy(alpha = warmLightIntensity)))
                            }
                        }
                    }
                }
            }
        }
        }
        if (showAbout) {
            AlertDialog(
                onDismissRequest = { showAbout = false },
                title = { Text("KronosRead") },
                text = { Text("Un lector de libros de Kronos Empire. Biblioteca local y herramientas de lectura diseñadas para funcionar sin conexión cuando sus recursos estén disponibles. Versión 0.27.0.") },
                confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Cerrar") } }
            )
        }
    }
}

@Composable
private fun LibraryBookCard(book: DocumentEntity, onOpen: () -> Unit, onFavorite: () -> Unit, onStatus: (String) -> Unit, onCollection: () -> Unit, onEditMetadata: () -> Unit, onRemove: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var coverBitmap by remember(book.id, book.localPath) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(book.id, book.localPath) {
        if (book.localPath.substringAfterLast('.', "").equals("epub", true)) {
            coverBitmap = withContext(Dispatchers.IO) {
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(book.id.toByteArray()).joinToString("") { "%02x".format(it) }
                val coverFile = File(context.filesDir, "covers/$digest")
                val source = File(book.localPath)
                if (!coverFile.isFile) EpubTextExtractor.extractCover(source, coverFile)
                if (coverFile.isFile) decodeCoverThumbnail(coverFile) else null
            }
        }
    }
    var menuOpen by remember(book.id) { mutableStateOf(false) }
    var confirmDelete by remember(book.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.Top) {
            if (coverBitmap != null) {
                Image(bitmap = coverBitmap!!.asImageBitmap(), contentDescription = "Portada de ${book.title}",
                    modifier = Modifier.width(76.dp).height(108.dp), contentScale = ContentScale.Crop)
            } else {
                Surface(modifier = Modifier.width(76.dp).height(108.dp), color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                    Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                        Text(book.localPath.substringAfterLast('.', "LIBRO").uppercase().take(5), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 3)
            if (book.author.isNotBlank()) Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
                Text(book.localPath.substringAfterLast('.', "archivo").uppercase(), Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Text(book.readingStatus, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            if (book.collectionName.isNotBlank()) Text(book.collectionName, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onFavorite) { Text(if (book.isFavorite) "★" else "☆") }
                Box {
                    TextButton(onClick = { menuOpen = true }) { Text("⋮") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        listOf("Pendiente", "Leyendo", "Terminado").forEach { status ->
                            DropdownMenuItem(text = { Text(status) }, onClick = { menuOpen = false; onStatus(status) })
                        }
                        DropdownMenuItem(text = { Text("Editar título y autor…") }, onClick = { menuOpen = false; onEditMetadata() })
                        DropdownMenuItem(text = { Text("Asignar colección…") }, onClick = { menuOpen = false; onCollection() })
                        DropdownMenuItem(text = { Text("Eliminar de biblioteca") }, onClick = { menuOpen = false; confirmDelete = true })
                    }
                }
            }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminar libro") },
            text = { Text("Se quitará el libro de la biblioteca y se borrará la copia local de KronosRead. Esta acción no se puede deshacer.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onRemove() }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } }
        )
    }
}


private fun decodeCoverThumbnail(file: File): android.graphics.Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 320 || bounds.outHeight / sample > 480) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtMost(16) }
    BitmapFactory.decodeFile(file.absolutePath, options)
}.getOrNull()


private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()
