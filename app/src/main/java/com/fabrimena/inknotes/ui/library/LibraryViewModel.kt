package com.fabrimena.inknotes.ui.library

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fabrimena.inknotes.data.local.DocumentEntity
import com.fabrimena.inknotes.data.local.FolderEntity
import com.fabrimena.inknotes.data.repository.ImportResult
import com.fabrimena.inknotes.data.repository.LibraryRepository
import com.fabrimena.inknotes.domain.ink.PageTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class FolderItem(val folder: FolderEntity, val itemCount: Int)

/** Lo que muestra una carpeta de la biblioteca (o la raíz). */
@Immutable
data class LibraryState(
    /** Carpeta abierta, o `null` en la raíz. */
    val folder: FolderEntity?,
    /** Ruta desde la raíz hasta la carpeta abierta (sin incluirla). */
    val path: List<FolderEntity>,
    val folders: List<FolderItem>,
    val documents: List<DocumentEntity>,
    /** Todas las carpetas, para el diálogo de mover. */
    val allFolders: List<FolderEntity>,
    /** La carpeta abierta ya no existe (se borró). */
    val missing: Boolean,
)

/** Mensajes breves para el usuario. */
enum class LibraryMessage { IMPORT_FAILED, MOVE_INVALID }

class LibraryViewModel(
    private val folderId: Long?,
    private val repository: LibraryRepository,
) : ViewModel() {

    /** `null` mientras se lee la base de datos, para no mostrar el estado vacío por un instante. */
    val state: StateFlow<LibraryState?> =
        combine(repository.observeFolders(), repository.observeDocuments()) { folders, documents ->
            buildState(folders, documents)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    var isImporting by mutableStateOf(false)
        private set

    private val messageChannel = Channel<LibraryMessage>(Channel.BUFFERED)
    val messages: Flow<LibraryMessage> = messageChannel.receiveAsFlow()

    private var isCreating = false

    fun createFolder(name: String) {
        viewModelScope.launch { repository.createFolder(folderId, name) }
    }

    fun createNotebook(title: String, template: PageTemplate, onCreated: (Long) -> Unit) {
        if (isCreating) return
        isCreating = true
        viewModelScope.launch {
            try {
                onCreated(repository.createNotebook(folderId, title, template))
            } finally {
                isCreating = false
            }
        }
    }

    fun importPdf(uri: Uri, onImported: (Long) -> Unit) {
        if (isImporting) return
        isImporting = true
        viewModelScope.launch {
            try {
                when (val result = repository.importPdf(folderId, uri)) {
                    is ImportResult.Success -> onImported(result.documentId)
                    ImportResult.Unreadable -> messageChannel.send(LibraryMessage.IMPORT_FAILED)
                }
            } finally {
                isImporting = false
            }
        }
    }

    fun renameFolder(id: Long, name: String) {
        viewModelScope.launch { repository.renameFolder(id, name) }
    }

    fun moveFolder(id: Long, target: Long?) {
        viewModelScope.launch {
            if (!repository.moveFolder(id, target)) messageChannel.send(LibraryMessage.MOVE_INVALID)
        }
    }

    fun deleteFolder(id: Long) {
        viewModelScope.launch { repository.deleteFolder(id) }
    }

    fun renameDocument(id: Long, title: String) {
        viewModelScope.launch { repository.renameDocument(id, title) }
    }

    fun moveDocument(id: Long, target: Long?) {
        viewModelScope.launch { repository.moveDocument(id, target) }
    }

    fun deleteDocument(id: Long) {
        viewModelScope.launch { repository.deleteDocument(id) }
    }

    private fun buildState(folders: List<FolderEntity>, documents: List<DocumentEntity>): LibraryState {
        val byId = folders.associateBy { it.id }
        val current = folderId?.let { byId[it] }
        val path = ArrayList<FolderEntity>()
        var parent = current?.parentId
        while (parent != null) {
            val folder = byId[parent] ?: break
            path.add(0, folder)
            parent = folder.parentId
            if (path.size > folders.size) break
        }
        val childCounts = HashMap<Long, Int>()
        folders.forEach { f -> f.parentId?.let { childCounts[it] = (childCounts[it] ?: 0) + 1 } }
        documents.forEach { d -> d.folderId?.let { childCounts[it] = (childCounts[it] ?: 0) + 1 } }
        return LibraryState(
            folder = current,
            path = path,
            folders = folders.filter { it.parentId == folderId }.map { FolderItem(it, childCounts[it.id] ?: 0) },
            documents = documents.filter { it.folderId == folderId },
            allFolders = folders,
            missing = folderId != null && current == null,
        )
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
