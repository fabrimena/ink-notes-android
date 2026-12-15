package com.fabrimena.inknotes.ink

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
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

/** Adapta un [PathSink] al `Path` de Android. */
class AndroidPathSink(val path: Path = Path()) : PathSink {
    override fun moveTo(x: Float, y: Float) = path.moveTo(x, y)
    override fun lineTo(x: Float, y: Float) = path.lineTo(x, y)
    override fun quadTo(cx: Float, cy: Float, x: Float, y: Float) = path.quadTo(cx, cy, x, y)
    override fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float) =
        path.cubicTo(c1x, c1y, c2x, c2y, x, y)

    override fun close() = path.close()
}

/**
 * Geometría lista para dibujar de un elemento. Se calcula una vez por elemento y se reutiliza en cada
 * cuadro y cada vez que se vuelve a grabar la página, porque los elementos son inmutables.
 */
class ItemGeometry(
    val main: Path,
    val grid: Path? = null,
    val labels: List<ShapeLabel> = emptyList(),
)

/** Pinturas reutilizables. Cada hilo que dibuja debe tener las suyas. */
class InkPaints {
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    /** El marcador multiplica su color con el fondo: el texto debajo sigue negro, como con un resaltador real. */
    val highlighter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        blendMode = BlendMode.MULTIPLY
    }

    val shape = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.35f
    }

    val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.SANS_SERIF
    }

    val templateLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.5f
        color = TEMPLATE_LINE
    }

    val templateMargin = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.6f
        color = TEMPLATE_MARGIN
    }

    val templateDot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
        strokeCap = Paint.Cap.ROUND
        color = TEMPLATE_DOT
    }

    private companion object {
        val TEMPLATE_LINE = Color.rgb(0xC6, 0xD2, 0xE1)
        val TEMPLATE_MARGIN = Color.rgb(0xEA, 0xB4, 0xB4)
        val TEMPLATE_DOT = Color.rgb(0xA9, 0xB4, 0xC4)
    }
}

/** Dibujo de la tinta y las plantillas sobre un `Canvas` de Android, en unidades de página. */
object InkRenderer {

    /** Opacidad del marcador (0-255). */
    const val HIGHLIGHTER_ALPHA = 140

    /** Opacidad de la cuadrícula de los planos cartesianos (0-255). */
    const val GRID_ALPHA = 80

    fun geometry(item: InkItem): ItemGeometry = when (item) {
        is Stroke -> ItemGeometry(AndroidPathSink().also { StrokeGeometry.emit(item, it) }.path)
        is Shape -> {
            val main = AndroidPathSink().also { ShapeGeometry.emitOutline(item, it) }.path
            val grid = if (item.hasGrid) AndroidPathSink().also { ShapeGeometry.emitGrid(item, it) }.path else null
            ItemGeometry(main, grid, ShapeGeometry.labels(item))
        }
    }

    /**
     * Dibuja [items] en orden, pero primero los del marcador: así quedan debajo de la tinta y nunca la
     * opacan. Los elementos de [exclude] se omiten (por ejemplo, la selección mientras se mueve).
     */
    fun drawItems(
        canvas: Canvas,
        items: List<InkItem>,
        paints: InkPaints,
        geometry: (InkItem) -> ItemGeometry = ::geometry,
        exclude: Set<InkItem>? = null,
    ) {
        for (item in items) {
            if (item is Stroke && item.tool == InkTool.HIGHLIGHTER && exclude?.contains(item) != true) {
                draw(canvas, item, geometry(item), paints)
            }
        }
        for (item in items) {
            if ((item !is Stroke || item.tool != InkTool.HIGHLIGHTER) && exclude?.contains(item) != true) {
                draw(canvas, item, geometry(item), paints)
            }
        }
    }

    fun draw(canvas: Canvas, item: InkItem, geometry: ItemGeometry, paints: InkPaints) {
        when (item) {
            is Stroke -> when (item.tool) {
                InkTool.PEN -> {
                    paints.pen.color = item.color
                    canvas.drawPath(geometry.main, paints.pen)
                }

                InkTool.HIGHLIGHTER -> {
                    applyHighlighter(paints.highlighter, item.color, item.width)
                    canvas.drawPath(geometry.main, paints.highlighter)
                }
            }

            is Shape -> {
                geometry.grid?.let { grid ->
                    paints.grid.color = withAlpha(item.color, GRID_ALPHA)
                    canvas.drawPath(grid, paints.grid)
                }
                paints.shape.color = item.color
                paints.shape.strokeWidth = item.width
                canvas.drawPath(geometry.main, paints.shape)
                if (geometry.labels.isNotEmpty()) {
                    paints.label.color = item.color
                    for (label in geometry.labels) {
                        paints.label.textSize = label.size
                        paints.label.textAlign = when (label.align) {
                            ShapeLabel.Align.LEFT -> Paint.Align.LEFT
                            ShapeLabel.Align.CENTER -> Paint.Align.CENTER
                            ShapeLabel.Align.RIGHT -> Paint.Align.RIGHT
                        }
                        canvas.drawText(label.text, label.x, label.y, paints.label)
                    }
                }
            }
        }
    }

    fun applyHighlighter(paint: Paint, color: Int, width: Float) {
        paint.color = withAlpha(color, HIGHLIGHTER_ALPHA)
        paint.strokeWidth = width
    }

    /** Renglones, cuadrícula o puntos de una página en blanco. */
    fun drawTemplate(canvas: Canvas, template: PageTemplate, width: Float, height: Float, paints: InkPaints) {
        if (template == PageTemplate.BLANK) return
        val lines = TemplateGeometry.lines(template, width, height)
        if (lines.isNotEmpty()) canvas.drawLines(lines, paints.templateLine)
        TemplateGeometry.marginLine(template, height)?.let { canvas.drawLines(it, paints.templateMargin) }
        val dots = TemplateGeometry.dots(template, width, height)
        if (dots.isNotEmpty()) canvas.drawPoints(dots, paints.templateDot)
    }

    fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)
}
