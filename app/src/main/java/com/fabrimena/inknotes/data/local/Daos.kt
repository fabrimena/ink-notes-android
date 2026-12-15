package com.fabrimena.inknotes.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {

    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders")
    suspend fun getAll(): List<FolderEntity>

    @Insert
    suspend fun insert(folder: FolderEntity): Long

    @Query("UPDATE folders SET name = :name, updated_at = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE folders SET parent_id = :parentId, updated_at = :updatedAt WHERE id = :id")
    suspend fun move(id: Long, parentId: Long?, updatedAt: Long)

    @Query("DELETE FROM folders WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)
}

@Dao
interface DocumentDao {

    @Query("SELECT * FROM documents ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getById(id: Long): DocumentEntity?

    @Query("SELECT * FROM documents WHERE folder_id IN (:folderIds)")
    suspend fun getInFolders(folderIds: List<Long>): List<DocumentEntity>

    @Insert
    suspend fun insert(document: DocumentEntity): Long

    @Query("UPDATE documents SET title = :title, updated_at = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, title: String, updatedAt: Long)

    @Query("UPDATE documents SET folder_id = :folderId WHERE id = :id")
    suspend fun move(id: Long, folderId: Long?)

    @Query("UPDATE documents SET updated_at = :updatedAt WHERE id = :id")
    suspend fun touch(id: Long, updatedAt: Long)

    @Query("UPDATE documents SET page_count = :pageCount, updated_at = :updatedAt WHERE id = :id")
    suspend fun setPageCount(id: Long, pageCount: Int, updatedAt: Long)

    @Query("DELETE FROM documents WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)
}

@Dao
interface PageDao {

    @Query("SELECT * FROM pages WHERE document_id = :documentId ORDER BY position")
    suspend fun getForDocument(documentId: Long): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun getById(id: Long): PageEntity?

    @Insert
    suspend fun insert(page: PageEntity): Long

    @Insert
    suspend fun insertAll(pages: List<PageEntity>): List<Long>

    /** Abre un hueco en [position] para insertar una página. */
    @Query("UPDATE pages SET position = position + 1 WHERE document_id = :documentId AND position >= :position")
    suspend fun shiftFrom(documentId: Long, position: Int)

    /** Cierra el hueco que deja una página eliminada. */
    @Query("UPDATE pages SET position = position - 1 WHERE document_id = :documentId AND position > :position")
    suspend fun closeGap(documentId: Long, position: Int)

    @Query("UPDATE pages SET template = :template WHERE id = :id")
    suspend fun setTemplate(id: Long, template: String)

    @Query("SELECT COUNT(*) FROM pages WHERE document_id = :documentId")
    suspend fun count(documentId: Long): Int

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM pages WHERE document_id IN (:documentIds)")
    suspend fun deleteForDocuments(documentIds: List<Long>)
}
