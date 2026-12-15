package com.fabrimena.inknotes.ui.editor

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fabrimena.inknotes.R
import com.fabrimena.inknotes.data.files.PdfSource
import com.fabrimena.inknotes.data.files.ThumbnailPage
import com.fabrimena.inknotes.data.files.ThumbnailRenderer
import com.fabrimena.inknotes.data.local.DocumentKind
import com.fabrimena.inknotes.data.repository.DocumentRepository
import com.fabrimena.inknotes.data.repository.LibraryRepository
import com.fabrimena.inknotes.data.settings.ToolSettingsStore
import com.fabrimena.inknotes.domain.ink.InkDocument
import com.fabrimena.inknotes.domain.ink.InkPage
import com.fabrimena.inknotes.domain.ink.PageTemplate
import com.fabrimena.inknotes.export.ExportPage
import com.fabrimena.inknotes.export.PdfExporter
import com.fabrimena.inknotes.ui.canvas.ViewportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Documento abierto: la tinta editable y el PDF de fondo (si tiene). */
class EditorSession(
    val document: InkDocument,
    val pdf: PdfSource?,
    val kind: DocumentKind,
    val defaultTemplate: PageTemplate,
)

sealed interface EditorEvent {
    data class Message(@StringRes val text: Int) : EditorEvent
    data class Share(val uri: Uri) : EditorEvent
    data class ScrollToPage(val index: Int) : EditorEvent
}

/**
 * Estado del editor.
 *
 * La tinta vive en memoria ([InkDocument]) y se guarda por página: cada cambio marca su página y, cuando el
 * usuario deja de escribir un momento, se escriben solo los archivos de las páginas marcadas. También se
 * guarda al pasar a segundo plano y al salir. Las escrituras corren en el ámbito de la app y en orden, así
 * un guardado nunca se pierde aunque el ViewModel ya se haya destruido.
 */
class EditorViewModel(
    private val documentId: Long,
    private val repository: DocumentRepository,
    private val thumbnails: ThumbnailRenderer,
    private val exporter: PdfExporter,
    private val settingsStore: ToolSettingsStore,
    private val applicationScope: CoroutineScope,
) : ViewModel() {

    var session by mutableStateOf<EditorSession?>(null)
        private set
    var isMissing by mutableStateOf(false)
        private set
    var title by mutableStateOf("")
        private set
    var currentPage by mutableIntStateOf(0)
        private set
    var pageCount by mutableIntStateOf(0)
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var hasSelection by mutableStateOf(false)
        private set
    var isExporting by mutableStateOf(false)
        private set

    val tools = ToolState(settingsStore.load())

    /** Zoom y posición del lienzo, para restaurarlos si la vista se vuelve a crear. */
    var viewport: ViewportState? = null

    private val eventChannel = Channel<EditorEvent>(Channel.BUFFERED)
    val events: Flow<EditorEvent> = eventChannel.receiveAsFlow()

    private val dirtyPages = HashSet<Long>()
    private val writeMutex = Mutex()
    private var contentChanged = false
    private var saveJob: Job? = null
    private var isFinished = false

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val loaded = repository.load(documentId)
        if (loaded == null) {
            isMissing = true
            return
        }
        val pdf = if (loaded.document.kind == DocumentKind.PDF) {
            withContext(Dispatchers.IO) { PdfSource.open(repository.pdfFile(documentId)) }
        } else {
            null
        }
        val pages = loaded.pages.map { page ->
            InkPage(page.id, page.pdfPageIndex, page.template, page.width, page.height, loaded.ink[page.id].orEmpty())
        }
        val document = InkDocument(pages)
        document.addListener { pageIds -> onPagesChanged(document, pageIds) }
        document.addHistoryListener {
            canUndo = document.canUndo
            canRedo = document.canRedo
        }
        title = loaded.document.title
        pageCount = pages.size
        session = EditorSession(document, pdf, loaded.document.kind, loaded.document.defaultTemplate)
    }

    // --- Lienzo ----------------------------------------------------------------------------------

    fun onCurrentPageChanged(index: Int) {
        currentPage = index
    }

    fun onSelectionChanged(active: Boolean) {
        hasSelection = active
    }

    fun undo() {
        session?.document?.undo()
    }

    fun redo() {
        session?.document?.redo()
    }

    // --- Guardado --------------------------------------------------------------------------------

    private fun onPagesChanged(document: InkDocument, pageIds: Set<Long>) {
        pageCount = document.pages.size
        if (pageIds.isEmpty()) return
        dirtyPages += pageIds
        contentChanged = true
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            persist()
        }
    }

    /** Copia lo pendiente en el hilo principal y lo escribe en el ámbito de la app, en orden. */
    private fun persist(): Job? {
        val document = session?.document ?: return null
        if (dirtyPages.isEmpty()) return null
        val snapshot = dirtyPages.mapNotNull { id -> document.page(id)?.let { id to it.items.toList() } }
        dirtyPages.clear()
        return applicationScope.launch {
            writeMutex.withLock {
                snapshot.forEach { (pageId, items) -> repository.saveInk(documentId, pageId, items) }
                repository.touch(documentId)
            }
        }
    }

    /** Guarda de inmediato; se usa cuando la app pasa a segundo plano. */
    fun saveNow() {
        saveJob?.cancel()
        persist()
        settingsStore.save(tools.snapshot())
    }

    /** Se llama al salir: guarda lo pendiente y actualiza la miniatura si la tinta cambió. */
    fun finish() {
        if (isFinished) return
        isFinished = true
        saveJob?.cancel()
        val pending = persist()
        settingsStore.save(tools.snapshot())
        val document = session?.document ?: return
        if (!contentChanged) return
        val first = document.pages.firstOrNull() ?: return
        val page = ThumbnailPage(first.pdfPageIndex, first.template, first.width, first.height, first.items.toList())
        applicationScope.launch {
            pending?.join()
            writeMutex.withLock {
                thumbnails.renderFromFile(documentId, page)
                // Una fecha nueva hace que la biblioteca vuelva a leer la miniatura.
                repository.touch(documentId)
            }
        }
    }

    override fun onCleared() {
        finish()
        session?.pdf?.close()
    }

    // --- Páginas ---------------------------------------------------------------------------------

    fun addPageAfterCurrent() {
        val current = session ?: return
        val document = current.document
        val index = currentPage.coerceIn(0, (document.pages.size - 1).coerceAtLeast(0))
        val reference = document.pages.getOrNull(index)
        // La página nueva copia la plantilla de la actual; en un PDF usa la del documento.
        val template = if (reference != null && reference.pdfPageIndex == null) reference.template else current.defaultTemplate
        val width = reference?.width ?: LibraryRepository.PAGE_WIDTH
        val height = reference?.height ?: LibraryRepository.PAGE_HEIGHT
        viewModelScope.launch {
            val entity = repository.insertPage(documentId, index + 1, template, width, height)
            document.insertPage(index + 1, InkPage(entity.id, null, template, width, height, emptyList()))
            pageCount = document.pages.size
            eventChannel.send(EditorEvent.ScrollToPage(index + 1))
        }
    }

    fun deleteCurrentPage() {
        val document = session?.document ?: return
        if (document.pages.size <= 1) {
            eventChannel.trySend(EditorEvent.Message(R.string.page_delete_last))
            return
        }
        val index = currentPage
        val page = document.pages.getOrNull(index) ?: return
        viewModelScope.launch {
            dirtyPages.remove(page.id)
            repository.deletePage(documentId, page.id)
            document.removePage(page.id)
            pageCount = document.pages.size
            if (index == 0) contentChanged = true
        }
    }

    fun currentPageIsPdf(): Boolean = session?.document?.pages?.getOrNull(currentPage)?.pdfPageIndex != null

    fun currentPageTemplate(): PageTemplate =
        session?.document?.pages?.getOrNull(currentPage)?.template ?: PageTemplate.BLANK

    fun setCurrentPageTemplate(template: PageTemplate) {
        val document = session?.document ?: return
        val page = document.pages.getOrNull(currentPage) ?: return
        if (page.pdfPageIndex != null) {
            eventChannel.trySend(EditorEvent.Message(R.string.template_pdf_page))
            return
        }
        document.setTemplate(page.id, template)
        viewModelScope.launch { repository.setTemplate(page.id, template) }
    }

    fun rename(newTitle: String) {
        title = newTitle
        viewModelScope.launch { repository.rename(documentId, newTitle) }
    }

    // --- Exportar --------------------------------------------------------------------------------

    private fun exportSnapshot(): List<ExportPage>? = session?.document?.pages?.map {
        ExportPage(it.pdfPageIndex, it.template, it.width, it.height, it.items.toList())
    }

    fun exportTo(uri: Uri) {
        val pages = exportSnapshot() ?: return
        runExport {
            exporter.exportToUri(pages, repository.pdfFile(documentId), uri)
            eventChannel.send(EditorEvent.Message(R.string.export_done))
        }
    }

    fun share() {
        val pages = exportSnapshot() ?: return
        runExport {
            val uri = exporter.exportForSharing(pages, repository.pdfFile(documentId), title)
            eventChannel.send(EditorEvent.Share(uri))
        }
    }

    private fun runExport(block: suspend () -> Unit) {
        if (isExporting) return
        isExporting = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                eventChannel.send(EditorEvent.Message(R.string.export_failed))
            } catch (_: OutOfMemoryError) {
                eventChannel.send(EditorEvent.Message(R.string.export_failed))
            } finally {
                isExporting = false
            }
        }
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 1_200L
    }
}
