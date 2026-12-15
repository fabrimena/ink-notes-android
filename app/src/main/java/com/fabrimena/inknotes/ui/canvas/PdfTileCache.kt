package com.fabrimena.inknotes.ui.canvas

import android.graphics.Bitmap
import android.graphics.RectF
import android.util.LruCache
import com.fabrimena.inknotes.data.files.PdfSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Bitmaps de las páginas del PDF, en dos niveles:
 *
 * - **Base**: la página completa a la resolución del ancho de pantalla. Se cachean varias (LRU por bytes)
 *   para que desplazarse no vuelva a dibujar el PDF.
 * - **Detalle**: con zoom, solo la región visible a la resolución exacta de la pantalla. Se pide cuando el
 *   usuario deja de mover la vista, y mientras tanto se ve la base ampliada.
 *
 * Todo se dibuja en el hilo del PDF; aquí solo se decide qué pedir. Se usa desde el hilo principal.
 */
class PdfTileCache(
    private val pdf: PdfSource,
    private val scope: CoroutineScope,
    private val onUpdated: () -> Unit,
) {
    private class Base(val bitmap: Bitmap, val widthPx: Int)

    class Tile(val rect: RectF, val scale: Float, val bitmap: Bitmap)

    private val bases = object : LruCache<Int, Base>(BASE_CACHE_BYTES) {
        override fun sizeOf(key: Int, value: Base): Int = value.bitmap.allocationByteCount
    }
    private val pendingBases = HashMap<Int, Int>()
    private val tiles = HashMap<Int, Tile>()
    private val tileJobs = HashMap<Int, Job>()

    /**
     * Bitmap base de la página [pdfIndex] para dibujarla a [targetWidthPx]. Si no hay uno con resolución
     * adecuada lo pide, y mientras tanto devuelve el que haya (o `null`).
     */
    fun base(pdfIndex: Int, pageWidth: Float, pageHeight: Float, targetWidthPx: Int): Bitmap? {
        val wanted = quantize(targetWidthPx)
        val cached = bases.get(pdfIndex)
        val adequate = cached != null && cached.widthPx >= wanted * 0.85f && cached.widthPx <= wanted * 1.6f
        if (!adequate && pendingBases[pdfIndex] != wanted) {
            pendingBases[pdfIndex] = wanted
            scope.launch {
                val scale = wanted / pageWidth
                val bitmap = pdf.render(pdfIndex, 0f, 0f, pageWidth, pageHeight, scale)
                if (pendingBases[pdfIndex] == wanted) pendingBases.remove(pdfIndex)
                if (bitmap != null) {
                    bases.put(pdfIndex, Base(bitmap, wanted))
                    onUpdated()
                }
            }
        }
        return cached?.bitmap
    }

    /** Pide la página [pdfIndex] con anticipación, sin necesitarla todavía. */
    fun prefetch(pdfIndex: Int, pageWidth: Float, pageHeight: Float, targetWidthPx: Int) {
        base(pdfIndex, pageWidth, pageHeight, targetWidthPx)
    }

    fun tile(pdfIndex: Int): Tile? = tiles[pdfIndex]

    /**
     * Actualiza el mosaico de detalle de una página visible. [visible] es la parte visible de la página en
     * unidades de página y [scale] los píxeles por punto actuales.
     */
    fun requestTile(pdfIndex: Int, pageWidth: Float, pageHeight: Float, visible: RectF, scale: Float) {
        val current = tiles[pdfIndex]
        if (current != null && abs(current.scale - scale) / scale < 0.08f && current.rect.contains(visible)) return

        // Margen alrededor de lo visible para poder desplazarse un poco sin volver a pedirlo.
        var margin = 0.2f
        var rect: RectF
        do {
            rect = RectF(
                max(0f, visible.left - visible.width() * margin),
                max(0f, visible.top - visible.height() * margin),
                min(pageWidth, visible.right + visible.width() * margin),
                min(pageHeight, visible.bottom + visible.height() * margin),
            )
            margin -= 0.1f
        } while (rect.width() * rect.height() * scale * scale > MAX_TILE_PIXELS && margin >= 0f)
        var tileScale = scale
        val pixels = rect.width() * rect.height() * scale * scale
        if (pixels > MAX_TILE_PIXELS) tileScale = scale * sqrt(MAX_TILE_PIXELS / pixels)

        tileJobs[pdfIndex]?.cancel()
        tileJobs[pdfIndex] = scope.launch {
            val bitmap = pdf.render(pdfIndex, rect.left, rect.top, rect.width(), rect.height(), tileScale)
            if (bitmap != null) {
                tiles[pdfIndex] = Tile(rect, tileScale, bitmap)
                onUpdated()
            }
            tileJobs.remove(pdfIndex)
        }
    }

    /** Quita los mosaicos de las páginas que ya no se ven o cuando el zoom ya no los necesita. */
    fun retainTiles(visiblePdfIndices: Set<Int>) {
        val iterator = tiles.keys.iterator()
        while (iterator.hasNext()) {
            val key = iterator.next()
            if (key !in visiblePdfIndices) {
                iterator.remove()
                tileJobs.remove(key)?.cancel()
            }
        }
    }

    fun clearTiles() {
        tiles.clear()
        tileJobs.values.forEach { it.cancel() }
        tileJobs.clear()
    }

    fun clear() {
        clearTiles()
        bases.evictAll()
        pendingBases.clear()
    }

    private fun quantize(widthPx: Int): Int = ((widthPx + 127) / 128 * 128).coerceIn(256, MAX_BASE_WIDTH)

    private companion object {
        const val BASE_CACHE_BYTES = 112 * 1024 * 1024
        const val MAX_BASE_WIDTH = 2048
        const val MAX_TILE_PIXELS = 6_000_000f
    }
}
