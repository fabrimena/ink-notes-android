package com.fabrimena.inknotes.data.repository

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.fabrimena.inknotes.data.files.FileLayout
import com.fabrimena.inknotes.data.files.PdfSource
import com.fabrimena.inknotes.data.files.ThumbnailPage
import com.fabrimena.inknotes.data.files.ThumbnailRenderer
import com.fabrimena.inknotes.data.local.AppDatabase
import com.fabrimena.inknotes.data.local.DocumentEntity
import com.fabrimena.inknotes.data.local.DocumentKind
import com.fabrimena.inknotes.data.local.FolderEntity
import com.fabrimena.inknotes.data.local.PageEntity
import com.fabrimena.inknotes.domain.ink.PageTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Resultado de importar un PDF. */
sealed interface ImportResult {
    data class Success(val documentId: Long) : ImportResult

    /** El archivo no se pudo leer, no es un PDF o está protegido con contraseña. */
    data object Unreadable : ImportResult
}

/** Carpetas y documentos de la biblioteca. La UI nunca habla directamente con Room ni con los archivos. */
class LibraryRepository(
    private val database: AppDatabase,
    private val files: FileLayout,
    private val thumbnails: ThumbnailRenderer,
    private val contentResolver: ContentResolver,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val folders = database.folderDao()
    private val documents = database.documentDao()
    private val pages = database.pageDao()

    fun observeFolders(): Flow<List<FolderEntity>> = folders.observeAll()

    fun observeDocuments(): Flow<List<DocumentEntity>> = documents.observeAll()

    // --- Carpetas --------------------------------------------------------------------------------

    suspend fun createFolder(parentId: Long?, name: String): Long {
        val now = clock()
        return folders.insert(FolderEntity(parentId = parentId, name = name.trim(), createdAt = now, updatedAt = now))
    }

    suspend fun renameFolder(id: Long, name: String) = folders.rename(id, name.trim(), clock())

    /** Mueve una carpeta. Devuelve falso si el destino es la misma carpeta o una de sus subcarpetas. */
    suspend fun moveFolder(id: Long, newParentId: Long?): Boolean {
        val parents = folders.getAll().associate { it.id to it.parentId }
        var current = newParentId
        while (current != null) {
            if (current == id) return false
            current = parents[current]
        }
        folders.move(id, newParentId, clock())
        return true
    }

    /** Borra la carpeta con todo su contenido: subcarpetas, documentos y sus archivos. */
    suspend fun deleteFolder(id: Long) {
        val all = folders.getAll()
        val children = all.groupBy { it.parentId }
        val toDelete = ArrayList<Long>()
        val pending = ArrayDeque(listOf(id))
        while (pending.isNotEmpty()) {
            val folderId = pending.removeFirstOrNull() ?: break
            toDelete += folderId
            children[folderId]?.forEach { pending.addLast(it.id) }
        }
        val documentIds = database.withTransaction {
            val ids = documents.getInFolders(toDelete).map { it.id }
            if (ids.isNotEmpty()) {
                pages.deleteForDocuments(ids)
                documents.delete(ids)
            }
            folders.delete(toDelete)
            ids
        }
        withContext(Dispatchers.IO) { documentIds.forEach(files::deleteDocumentFiles) }
    }

    // --- Documentos ------------------------------------------------------------------------------

    /** Crea un cuaderno con una primera página en blanco de tamaño carta. */
    suspend fun createNotebook(folderId: Long?, title: String, template: PageTemplate): Long {
        val now = clock()
        return database.withTransaction {
            val id = documents.insert(
                DocumentEntity(
                    folderId = folderId,
                    kind = DocumentKind.NOTEBOOK,
                    title = title.trim(),
                    pageCount = 1,
                    defaultTemplate = template,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            pages.insert(
                PageEntity(
                    documentId = id,
                    position = 0,
                    pdfPageIndex = null,
                    template = template,
                    width = PAGE_WIDTH,
                    height = PAGE_HEIGHT,
                ),
            )
            id
        }
    }

    /**
     * Copia el PDF de [uri] dentro de la app y crea un documento con una página por cada página del PDF.
     * La copia permite abrirlo aunque el original se mueva o se borre.
     */
    suspend fun importPdf(folderId: Long?, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        files.pdfDir.mkdirs()
        val temp = File(files.pdfDir, "import-${System.nanoTime()}.pdf")
        try {
            val input = contentResolver.openInputStream(uri) ?: return@withContext ImportResult.Unreadable
            input.use { source -> temp.outputStream().use { source.copyTo(it, BUFFER_SIZE) } }
        } catch (_: IOException) {
            temp.delete()
            return@withContext ImportResult.Unreadable
        } catch (_: SecurityException) {
            temp.delete()
            return@withContext ImportResult.Unreadable
        }

        val pdf = PdfSource.open(temp)
        if (pdf == null || pdf.pageCount == 0) {
            pdf?.close()
            temp.delete()
            return@withContext ImportResult.Unreadable
        }
        try {
            val sizes = pdf.pageSizes()
            val now = clock()
            val documentId = database.withTransaction {
                val id = documents.insert(
                    DocumentEntity(
                        folderId = folderId,
                        kind = DocumentKind.PDF,
                        title = displayName(uri),
                        pageCount = sizes.size,
                        defaultTemplate = PageTemplate.BLANK,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                pages.insertAll(
                    sizes.mapIndexed { index, (width, height) ->
                        PageEntity(
                            documentId = id,
                            position = index,
                            pdfPageIndex = index,
                            template = PageTemplate.BLANK,
                            width = width,
                            height = height,
                        )
                    },
                )
                id
            }
            val target = files.pdfFile(documentId)
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            val (width, height) = sizes[0]
            thumbnails.render(documentId, ThumbnailPage(0, PageTemplate.BLANK, width, height, emptyList()), pdf)
            documents.touch(documentId, clock())
            ImportResult.Success(documentId)
        } finally {
            pdf.close()
            temp.delete()
        }
    }

    suspend fun renameDocument(id: Long, title: String) = documents.rename(id, title.trim(), clock())

    suspend fun moveDocument(id: Long, folderId: Long?) = documents.move(id, folderId)

    suspend fun deleteDocument(id: Long) {
        database.withTransaction {
            pages.deleteForDocuments(listOf(id))
            documents.delete(listOf(id))
        }
        withContext(Dispatchers.IO) { files.deleteDocumentFiles(id) }
    }

    /** Nombre del archivo sin la extensión, o un título genérico si el proveedor no lo da. */
    private fun displayName(uri: Uri): String {
        val name = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
        } catch (_: RuntimeException) {
            null
        } ?: uri.lastPathSegment
        return name?.substringAfterLast('/')?.removeSuffix(".pdf")?.removeSuffix(".PDF")?.trim()
            ?.takeIf { it.isNotEmpty() } ?: DEFAULT_PDF_TITLE
    }

    companion object {
        /** Tamaño carta en puntos (8.5 × 11 pulgadas), el estándar de papel en Costa Rica. */
        const val PAGE_WIDTH = 612f
        const val PAGE_HEIGHT = 792f

        private const val BUFFER_SIZE = 64 * 1024
        private const val DEFAULT_PDF_TITLE = "Documento PDF"
    }
}
