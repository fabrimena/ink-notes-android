package com.fabrimena.inknotes.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.fabrimena.inknotes.domain.ink.PageTemplate

/** Carpeta de la biblioteca. [parentId] es `null` en las carpetas de la raíz. */
@Entity(
    tableName = "folders",
    indices = [Index(value = ["parent_id"])],
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "parent_id")
    val parentId: Long?,
    val name: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

/** Tipo de documento. Room lo guarda como texto con el nombre de la constante. */
enum class DocumentKind {
    /** Cuaderno de páginas en blanco con plantilla. */
    NOTEBOOK,

    /** PDF importado; sus páginas se dibujan de fondo y se puede escribir encima. */
    PDF,
}

@Entity(
    tableName = "documents",
    indices = [Index(value = ["folder_id"]), Index(value = ["updated_at"])],
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "folder_id")
    val folderId: Long?,
    val kind: DocumentKind,
    val title: String,
    @ColumnInfo(name = "page_count")
    val pageCount: Int,
    /** Plantilla de las páginas nuevas. */
    @ColumnInfo(name = "default_template")
    val defaultTemplate: PageTemplate,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

/**
 * Página de un documento. La tinta no vive aquí sino en un archivo binario por página (ver
 * `InkStore`): una página muy escrita puede pasar del límite de 2 MB por fila de SQLite en Android.
 */
@Entity(
    tableName = "pages",
    indices = [Index(value = ["document_id", "position"])],
)
data class PageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "document_id")
    val documentId: Long,
    val position: Int,
    /** Página del PDF de fondo, o `null` en las páginas en blanco. */
    @ColumnInfo(name = "pdf_page_index")
    val pdfPageIndex: Int?,
    val template: PageTemplate,
    /** Tamaño en puntos (1/72 de pulgada). */
    val width: Float,
    val height: Float,
)
