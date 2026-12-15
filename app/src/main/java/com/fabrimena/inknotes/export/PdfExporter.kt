package com.fabrimena.inknotes.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.fabrimena.inknotes.domain.ink.InkItem
import com.fabrimena.inknotes.domain.ink.InkTool
import com.fabrimena.inknotes.domain.ink.PageTemplate
import com.fabrimena.inknotes.domain.ink.PathSink
import com.fabrimena.inknotes.domain.ink.Shape
import com.fabrimena.inknotes.domain.ink.ShapeGeometry
import com.fabrimena.inknotes.domain.ink.ShapeLabel
import com.fabrimena.inknotes.domain.ink.Stroke
import com.fabrimena.inknotes.domain.ink.StrokeGeometry
import com.fabrimena.inknotes.domain.ink.TemplateGeometry
import com.fabrimena.inknotes.domain.ink.ellipse
import com.fabrimena.inknotes.domain.pdf.PdfCoordinates
import com.fabrimena.inknotes.ink.InkRenderer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** Copia de una página para exportarla sin tocar el estado del editor. */
data class ExportPage(
    val pdfPageIndex: Int?,
    val template: PageTemplate,
    val width: Float,
    val height: Float,
    val items: List<InkItem>,
)

/**
 * Exporta un documento a PDF.
 *
 * Las páginas del PDF original se copian tal cual (el texto sigue siendo texto y se puede seleccionar)
 * y la tinta se agrega encima como trazos vectoriales, con la misma geometría que se ve en pantalla.
 * Las páginas en blanco se crean con su plantilla.
 */
class PdfExporter(private val context: Context) {

    /** Exporta al archivo que el usuario eligió con el selector del sistema. */
    suspend fun exportToUri(pages: List<ExportPage>, sourcePdf: File?, uri: Uri) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Destino no disponible")
        output.use { export(pages, sourcePdf, it) }
    }

    /** Exporta a la caché y devuelve un URI que otras apps pueden leer, para compartirlo. */
    suspend fun exportForSharing(pages: List<ExportPage>, sourcePdf: File?, title: String): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, EXPORT_DIR).apply { mkdirs() }
        // Solo se conserva el último PDF compartido.
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "${safeFileName(title)}.pdf")
        file.outputStream().use { export(pages, sourcePdf, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    suspend fun export(pages: List<ExportPage>, sourcePdf: File?, output: OutputStream) = withContext(Dispatchers.IO) {
        PDFBoxResourceLoader.init(context.applicationContext)
        val memory = MemoryUsageSetting.setupMixed(MAX_MAIN_MEMORY_BYTES).setTempDir(context.cacheDir)
        val source = sourcePdf?.takeIf { it.exists() }?.let { PDDocument.load(it, memory) }
        try {
            PDDocument(memory).use { target ->
                for (page in pages) {
                    val index = page.pdfPageIndex
                    val pdPage = if (index != null && source != null && index < source.numberOfPages) {
                        target.importPage(source.getPage(index))
                    } else {
                        PDPage(PDRectangle(page.width, page.height)).also { target.addPage(it) }
                    }
                    writeInk(target, pdPage, page)
                }
                target.save(output)
            }
        } finally {
            source?.close()
        }
    }

    private fun writeInk(document: PDDocument, pdPage: PDPage, page: ExportPage) {
        val isBlank = page.pdfPageIndex == null
        if (page.items.isEmpty() && !(isBlank && page.template != PageTemplate.BLANK)) return

        val crop = pdPage.cropBox
        val rotation = pdPage.rotation
        val m = PdfCoordinates.displayToPdfMatrix(rotation, crop.lowerLeftX, crop.lowerLeftY, crop.upperRightX, crop.upperRightY)
        val (displayWidth, displayHeight) = PdfCoordinates.displaySize(rotation, crop.width, crop.height)

        PDPageContentStream(document, pdPage, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            cs.transform(Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
            // Por si el tamaño que reportó PdfRenderer no coincide exactamente con el CropBox.
            val sx = if (page.width > 0f) displayWidth / page.width else 1f
            val sy = if (page.height > 0f) displayHeight / page.height else 1f
            if (kotlin.math.abs(sx - 1f) > 1e-3f || kotlin.math.abs(sy - 1f) > 1e-3f) {
                cs.transform(Matrix(sx, 0f, 0f, sy, 0f, 0f))
            }
            val sink = ContentStreamSink(cs)

            if (isBlank) drawTemplate(cs, sink, page)

            val highlights = page.items.filter { it is Stroke && it.tool == InkTool.HIGHLIGHTER }
            if (highlights.isNotEmpty()) {
                cs.saveGraphicsState()
                cs.setGraphicsStateParameters(
                    PDExtendedGraphicsState().apply {
                        setStrokingAlphaConstant(InkRenderer.HIGHLIGHTER_ALPHA / 255f)
                        setNonStrokingAlphaConstant(InkRenderer.HIGHLIGHTER_ALPHA / 255f)
                        setBlendMode(BlendMode.MULTIPLY)
                    },
                )
                cs.setLineCapStyle(ROUND)
                cs.setLineJoinStyle(ROUND)
                for (item in highlights) {
                    val stroke = item as Stroke
                    setStrokingColor(cs, stroke.color)
                    cs.setLineWidth(stroke.width)
                    StrokeGeometry.emit(stroke, sink)
                    cs.stroke()
                }
                cs.restoreGraphicsState()
            }

            for (item in page.items) {
                when (item) {
                    is Stroke -> if (item.tool == InkTool.PEN) {
                        setFillColor(cs, item.color)
                        StrokeGeometry.emit(item, sink)
                        cs.fill()
                    }

                    is Shape -> drawShape(cs, sink, item)
                }
            }
        }
    }

    private fun drawShape(cs: PDPageContentStream, sink: ContentStreamSink, shape: Shape) {
        if (shape.hasGrid) {
            cs.saveGraphicsState()
            cs.setGraphicsStateParameters(
                PDExtendedGraphicsState().apply { setStrokingAlphaConstant(InkRenderer.GRID_ALPHA / 255f) },
            )
            setStrokingColor(cs, shape.color)
            cs.setLineWidth(GRID_WIDTH)
            ShapeGeometry.emitGrid(shape, sink)
            cs.stroke()
            cs.restoreGraphicsState()
        }
        setStrokingColor(cs, shape.color)
        cs.setLineWidth(shape.width)
        cs.setLineCapStyle(ROUND)
        cs.setLineJoinStyle(ROUND)
        ShapeGeometry.emitOutline(shape, sink)
        cs.stroke()

        val labels = ShapeGeometry.labels(shape)
        if (labels.isNotEmpty()) {
            val font = PDType1Font.HELVETICA
            setFillColor(cs, shape.color)
            for (label in labels) {
                val textWidth = font.getStringWidth(label.text) / 1000f * label.size
                val x = when (label.align) {
                    ShapeLabel.Align.LEFT -> label.x
                    ShapeLabel.Align.CENTER -> label.x - textWidth / 2f
                    ShapeLabel.Align.RIGHT -> label.x - textWidth
                }
                cs.beginText()
                cs.setFont(font, label.size)
                // La matriz de la página invierte el eje y; esta la vuelve a invertir para que el texto quede derecho.
                cs.setTextMatrix(Matrix(1f, 0f, 0f, -1f, x, label.y))
                cs.showText(label.text)
                cs.endText()
            }
        }
    }

    private fun drawTemplate(cs: PDPageContentStream, sink: ContentStreamSink, page: ExportPage) {
        val lines = TemplateGeometry.lines(page.template, page.width, page.height)
        if (lines.isNotEmpty()) {
            setStrokingColor(cs, TEMPLATE_LINE)
            cs.setLineWidth(0.5f)
            for (i in 0 until lines.size / 4) {
                cs.moveTo(lines[i * 4], lines[i * 4 + 1])
                cs.lineTo(lines[i * 4 + 2], lines[i * 4 + 3])
            }
            cs.stroke()
        }
        TemplateGeometry.marginLine(page.template, page.height)?.let { margin ->
            setStrokingColor(cs, TEMPLATE_MARGIN)
            cs.setLineWidth(0.6f)
            cs.moveTo(margin[0], margin[1])
            cs.lineTo(margin[2], margin[3])
            cs.stroke()
        }
        val dots = TemplateGeometry.dots(page.template, page.width, page.height)
        if (dots.isNotEmpty()) {
            setFillColor(cs, TEMPLATE_DOT)
            for (i in 0 until dots.size / 2) sink.ellipse(dots[i * 2], dots[i * 2 + 1], 0.7f, 0.7f)
            cs.fill()
        }
    }

    private fun setStrokingColor(cs: PDPageContentStream, color: Int) =
        cs.setStrokingColor(red(color), green(color), blue(color))

    private fun setFillColor(cs: PDPageContentStream, color: Int) =
        cs.setNonStrokingColor(red(color), green(color), blue(color))

    private fun red(color: Int): Float = ((color shr 16) and 0xFF) / 255f
    private fun green(color: Int): Float = ((color shr 8) and 0xFF) / 255f
    private fun blue(color: Int): Float = (color and 0xFF) / 255f

    /** Traduce la geometría al flujo de contenido del PDF; las cuadráticas se convierten a cúbicas. */
    private class ContentStreamSink(private val cs: PDPageContentStream) : PathSink {
        private var lastX = 0f
        private var lastY = 0f

        override fun moveTo(x: Float, y: Float) {
            cs.moveTo(x, y)
            lastX = x
            lastY = y
        }

        override fun lineTo(x: Float, y: Float) {
            cs.lineTo(x, y)
            lastX = x
            lastY = y
        }

        override fun quadTo(cx: Float, cy: Float, x: Float, y: Float) {
            cubicTo(
                lastX + 2f / 3f * (cx - lastX), lastY + 2f / 3f * (cy - lastY),
                x + 2f / 3f * (cx - x), y + 2f / 3f * (cy - y),
                x, y,
            )
        }

        override fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float) {
            cs.curveTo(c1x, c1y, c2x, c2y, x, y)
            lastX = x
            lastY = y
        }

        override fun close() {
            cs.closePath()
        }
    }

    private companion object {
        const val EXPORT_DIR = "exports"
        const val MAX_MAIN_MEMORY_BYTES = 64L * 1024 * 1024
        const val ROUND = 1
        const val GRID_WIDTH = 0.35f
        const val TEMPLATE_LINE = 0xFFC6D2E1.toInt()
        const val TEMPLATE_MARGIN = 0xFFEAB4B4.toInt()
        const val TEMPLATE_DOT = 0xFFA9B4C4.toInt()

        /** Nombre de archivo seguro a partir del título: solo letras, números, espacios, puntos y guiones. */
        fun safeFileName(title: String): String {
            val cleaned = title.map { if (it.isLetterOrDigit() || it in " ._-") it else '_' }.joinToString("").trim()
            return cleaned.ifEmpty { "documento" }.take(80)
        }
    }
}
