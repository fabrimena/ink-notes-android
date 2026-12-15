package com.fabrimena.inknotes.data.files

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.fabrimena.inknotes.domain.ink.InkItem
import com.fabrimena.inknotes.domain.ink.PageTemplate
import com.fabrimena.inknotes.ink.InkPaints
import com.fabrimena.inknotes.ink.InkRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/** Datos de la primera página que hacen falta para dibujar la miniatura. */
data class ThumbnailPage(
    val pdfPageIndex: Int?,
    val template: PageTemplate,
    val width: Float,
    val height: Float,
    val items: List<InkItem>,
)

/** Dibuja la miniatura de la primera página de un documento (PDF de fondo, plantilla y tinta). */
class ThumbnailRenderer(private val files: FileLayout) {

    suspend fun render(documentId: Long, page: ThumbnailPage, pdf: PdfSource?) {
        val scale = WIDTH_PX / page.width
        val background = if (pdf != null && page.pdfPageIndex != null) {
            pdf.render(page.pdfPageIndex, 0f, 0f, page.width, page.height, scale)
        } else {
            null
        }
        withContext(Dispatchers.IO) {
            val bitmap = background ?: Bitmap.createBitmap(
                WIDTH_PX.roundToInt(),
                (page.height * scale).roundToInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            ).apply { eraseColor(Color.WHITE) }
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            val paints = InkPaints()
            if (page.pdfPageIndex == null) {
                InkRenderer.drawTemplate(canvas, page.template, page.width, page.height, paints)
            }
            InkRenderer.drawItems(canvas, page.items, paints)
            write(files.thumbnail(documentId), bitmap)
        }
    }

    /** Abre el PDF del documento solo para dibujar la miniatura. */
    suspend fun renderFromFile(documentId: Long, page: ThumbnailPage) {
        val pdf = if (page.pdfPageIndex != null) {
            withContext(Dispatchers.IO) { PdfSource.open(files.pdfFile(documentId)) }
        } else {
            null
        }
        try {
            render(documentId, page, pdf)
        } finally {
            pdf?.close()
        }
    }

    private fun write(target: File, bitmap: Bitmap) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(temp).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    private companion object {
        const val WIDTH_PX = 360f
    }
}
