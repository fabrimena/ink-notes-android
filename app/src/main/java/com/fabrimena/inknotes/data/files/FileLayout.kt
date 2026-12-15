package com.fabrimena.inknotes.data.files

import android.content.Context
import java.io.File

/**
 * Dónde vive cada archivo de la app.
 *
 * ```
 * files/pdfs/<documento>.pdf          copia del PDF importado
 * files/ink/<documento>/<página>.ink  tinta de cada página (formato de InkCodec)
 * files/thumbs/<documento>.png        miniatura de la primera página
 * cache/exports/                      PDFs exportados para compartir
 * ```
 *
 * Solo `ink/` y la base de datos entran en el respaldo automático: los PDFs pueden pasar del límite
 * de 25 MB del respaldo y las miniaturas se pueden regenerar.
 */
class FileLayout(context: Context) {

    private val root: File = context.filesDir

    val pdfDir: File = File(root, "pdfs")
    val inkRoot: File = File(root, "ink")
    val thumbDir: File = File(root, "thumbs")
    val exportDir: File = File(context.cacheDir, "exports")
    val tempDir: File = context.cacheDir

    fun pdfFile(documentId: Long): File = File(pdfDir, "$documentId.pdf")

    fun inkDir(documentId: Long): File = File(inkRoot, documentId.toString())

    fun inkFile(documentId: Long, pageId: Long): File = File(inkDir(documentId), "$pageId.ink")

    fun thumbnail(documentId: Long): File = File(thumbDir, "$documentId.png")

    fun deleteDocumentFiles(documentId: Long) {
        pdfFile(documentId).delete()
        inkDir(documentId).deleteRecursively()
        thumbnail(documentId).delete()
    }
}
