package com.fabrimena.inknotes.data.repository

import androidx.room.withTransaction
import com.fabrimena.inknotes.data.files.FileLayout
import com.fabrimena.inknotes.data.files.InkStore
import com.fabrimena.inknotes.data.local.AppDatabase
import com.fabrimena.inknotes.data.local.DocumentEntity
import com.fabrimena.inknotes.data.local.PageEntity
import com.fabrimena.inknotes.domain.ink.InkItem
import com.fabrimena.inknotes.domain.ink.PageTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Documento leído de la base de datos con la tinta de todas sus páginas. */
class LoadedDocument(
    val document: DocumentEntity,
    val pages: List<PageEntity>,
    val ink: Map<Long, List<InkItem>>,
)

/** Operaciones del editor sobre un documento: tinta, páginas y metadatos. */
class DocumentRepository(
    private val database: AppDatabase,
    private val files: FileLayout,
    private val inkStore: InkStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val documents = database.documentDao()
    private val pages = database.pageDao()

    fun pdfFile(documentId: Long): File = files.pdfFile(documentId)

    suspend fun load(documentId: Long): LoadedDocument? {
        val document = documents.getById(documentId) ?: return null
        val pageList = pages.getForDocument(documentId)
        val ink = withContext(Dispatchers.IO) {
            pageList.associate { it.id to inkStore.read(documentId, it.id) }
        }
        return LoadedDocument(document, pageList, ink)
    }

    suspend fun saveInk(documentId: Long, pageId: Long, items: List<InkItem>) = withContext(Dispatchers.IO) {
        inkStore.write(documentId, pageId, items)
    }

    suspend fun touch(documentId: Long) = documents.touch(documentId, clock())

    suspend fun rename(documentId: Long, title: String) = documents.rename(documentId, title.trim(), clock())

    /** Inserta una página en blanco en [position] y recorre las siguientes. */
    suspend fun insertPage(documentId: Long, position: Int, template: PageTemplate, width: Float, height: Float): PageEntity =
        database.withTransaction {
            pages.shiftFrom(documentId, position)
            val page = PageEntity(
                documentId = documentId,
                position = position,
                pdfPageIndex = null,
                template = template,
                width = width,
                height = height,
            )
            val id = pages.insert(page)
            documents.setPageCount(documentId, pages.count(documentId), clock())
            page.copy(id = id)
        }

    suspend fun deletePage(documentId: Long, pageId: Long) {
        database.withTransaction {
            val page = pages.getById(pageId) ?: return@withTransaction
            pages.delete(pageId)
            pages.closeGap(documentId, page.position)
            documents.setPageCount(documentId, pages.count(documentId), clock())
        }
        withContext(Dispatchers.IO) { inkStore.delete(documentId, pageId) }
    }

    suspend fun setTemplate(pageId: Long, template: PageTemplate) = pages.setTemplate(pageId, template.name)
}
