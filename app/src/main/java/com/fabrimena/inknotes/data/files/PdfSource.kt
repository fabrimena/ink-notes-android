package com.fabrimena.inknotes.data.files

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.ceil

/**
 * PDF abierto con el `PdfRenderer` de Android.
 *
 * `PdfRenderer` no se puede usar desde varios hilos ni abrir dos páginas a la vez, así que todo el trabajo
 * pasa por un único hilo propio con prioridad un poco menor que la normal: el render de un PDF pesado nunca
 * compite con el hilo principal ni con el del lápiz.
 */
class PdfSource private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : Closeable {

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "pdf-render").apply { priority = Thread.NORM_PRIORITY - 1 }
    }
    private val dispatcher = executor.asCoroutineDispatcher()

    @Volatile
    private var closed = false

    val pageCount: Int = renderer.pageCount

    /** Tamaño (ancho, alto) en puntos de cada página. */
    suspend fun pageSizes(): List<Pair<Float, Float>> = withContext(dispatcher) {
        (0 until renderer.pageCount).map { index ->
            renderer.openPage(index).use { page -> page.width.toFloat() to page.height.toFloat() }
        }
    }

    /**
     * Dibuja la región ([left], [top], [width], [height]) de la página [index], en puntos, a [scale]
     * píxeles por punto. Devuelve `null` si el PDF ya se cerró o la página no existe.
     */
    suspend fun render(index: Int, left: Float, top: Float, width: Float, height: Float, scale: Float): Bitmap? =
        withContext(dispatcher) {
            if (closed || index !in 0 until renderer.pageCount) return@withContext null
            val bitmapWidth = ceil(width * scale).toInt().coerceIn(1, MAX_SIDE)
            val bitmapHeight = ceil(height * scale).toInt().coerceIn(1, MAX_SIDE)
            val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
            // PdfRenderer dibuja sobre lo que ya tiene el bitmap y los PDF casi nunca pintan el fondo.
            bitmap.eraseColor(Color.WHITE)
            val transform = Matrix().apply {
                setTranslate(-left, -top)
                postScale(scale, scale)
            }
            renderer.openPage(index).use { page ->
                page.render(bitmap, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
            bitmap
        }

    override fun close() {
        if (closed) return
        closed = true
        // Se cierra en su propio hilo, después de los renders pendientes.
        executor.execute {
            renderer.close()
            descriptor.close()
        }
        executor.shutdown()
    }

    companion object {
        private const val MAX_SIDE = 8192

        /** Abre [file], o devuelve `null` si no existe, está dañado o tiene contraseña. */
        fun open(file: File): PdfSource? {
            if (!file.exists()) return null
            val descriptor = try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } catch (_: IOException) {
                return null
            }
            return try {
                PdfSource(descriptor, PdfRenderer(descriptor))
            } catch (_: IOException) {
                descriptor.close()
                null
            } catch (_: SecurityException) {
                descriptor.close()
                null
            }
        }
    }
}
