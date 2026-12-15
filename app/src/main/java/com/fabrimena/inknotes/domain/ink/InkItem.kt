package com.fabrimena.inknotes.domain.ink

import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

/** Herramienta con la que se dibujó un trazo. El código se guarda en los archivos de tinta. */
enum class InkTool(val code: Int) {
    PEN(0),
    HIGHLIGHTER(1),
    ;

    companion object {
        fun fromCode(code: Int): InkTool = entries.firstOrNull { it.code == code } ?: PEN
    }
}

/**
 * Elemento dibujado en una página: un trazo a mano o una figura.
 *
 * Los elementos son inmutables. Mover, escalar o deshacer crea elementos nuevos, así que los cachés
 * de dibujo pueden usar la identidad del objeto como llave (las clases no redefinen `equals`).
 */
sealed class InkItem {
    abstract val id: Long
    abstract val color: Int
    abstract val bounds: Bounds

    abstract fun translated(dx: Float, dy: Float): InkItem

    /** Escala respecto a ([originX], [originY]). Los trazos escalan también su grosor; las figuras no. */
    abstract fun scaled(factor: Float, originX: Float, originY: Float): InkItem

    abstract fun withId(newId: Long): InkItem
}

/**
 * Trazo a mano alzada. [points] guarda tríos (x, y, presión) en unidades de página; la presión va de 0 a 1.
 * [width] es el grosor base: la presión lo modula al dibujar (ver [StrokeGeometry]).
 */
class Stroke(
    override val id: Long,
    val tool: InkTool,
    override val color: Int,
    val width: Float,
    val points: FloatArray,
) : InkItem() {

    val pointCount: Int get() = points.size / POINT_STRIDE

    fun x(i: Int): Float = points[i * POINT_STRIDE]
    fun y(i: Int): Float = points[i * POINT_STRIDE + 1]
    fun pressure(i: Int): Float = points[i * POINT_STRIDE + 2]

    override val bounds: Bounds by lazy(LazyThreadSafetyMode.NONE) {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var i = 0
        while (i < points.size) {
            minX = min(minX, points[i])
            maxX = max(maxX, points[i])
            minY = min(minY, points[i + 1])
            maxY = max(maxY, points[i + 1])
            i += POINT_STRIDE
        }
        Bounds(minX, minY, maxX, maxY).expanded(width / 2f + 0.5f)
    }

    override fun translated(dx: Float, dy: Float): Stroke {
        val moved = points.copyOf()
        var i = 0
        while (i < moved.size) {
            moved[i] += dx
            moved[i + 1] += dy
            i += POINT_STRIDE
        }
        return Stroke(id, tool, color, width, moved)
    }

    override fun scaled(factor: Float, originX: Float, originY: Float): Stroke {
        val scaled = points.copyOf()
        var i = 0
        while (i < scaled.size) {
            scaled[i] = originX + (scaled[i] - originX) * factor
            scaled[i + 1] = originY + (scaled[i + 1] - originY) * factor
            i += POINT_STRIDE
        }
        return Stroke(id, tool, color, width * factor, scaled)
    }

    override fun withId(newId: Long): Stroke = Stroke(newId, tool, color, width, points)

    companion object {
        const val POINT_STRIDE = 3
    }
}

/** Tipo de figura insertada. El código se guarda en los archivos de tinta. */
enum class ShapeKind(val code: Int) {
    LINE(0),
    ARROW(1),
    RECTANGLE(2),
    ELLIPSE(3),
    TRIANGLE(4),

    /** Plano cartesiano de cuatro cuadrantes con el origen al centro. */
    AXES(5),

    /** Solo el primer cuadrante, con el origen abajo a la izquierda. */
    AXES_QUADRANT(6),
    ;

    /** Las líneas y flechas se definen por sus extremos; el resto, por el rectángulo que las contiene. */
    val isLinear: Boolean get() = this == LINE || this == ARROW

    val isAxes: Boolean get() = this == AXES || this == AXES_QUADRANT

    companion object {
        fun fromCode(code: Int): ShapeKind = entries.firstOrNull { it.code == code } ?: RECTANGLE
    }
}

/**
 * Figura geométrica. Para líneas y flechas ([x1], [y1]) y ([x2], [y2]) son los extremos; para las demás
 * son dos esquinas opuestas del rectángulo que la contiene.
 */
class Shape(
    override val id: Long,
    val kind: ShapeKind,
    override val color: Int,
    val width: Float,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val flags: Int = 0,
) : InkItem() {

    val hasGrid: Boolean get() = flags and FLAG_GRID != 0
    val hasLabels: Boolean get() = flags and FLAG_LABELS != 0

    /** Rectángulo normalizado definido por las dos esquinas. */
    val frame: Bounds get() = Bounds.of(x1, y1, x2, y2)

    override val bounds: Bounds by lazy(LazyThreadSafetyMode.NONE) {
        val padding = when {
            kind.isAxes -> ShapeGeometry.LABEL_SIZE + width
            kind == ShapeKind.ARROW -> ShapeGeometry.arrowHeadLength(width) + width
            else -> width / 2f + 0.5f
        }
        frame.expanded(padding)
    }

    /** Contorno aplanado en polilíneas (x, y), para pruebas de contacto y selección. */
    val polylines: List<FloatArray> by lazy(LazyThreadSafetyMode.NONE) {
        FlatteningSink().also { ShapeGeometry.emitOutline(this, it) }.polylines()
    }

    override fun translated(dx: Float, dy: Float): Shape =
        Shape(id, kind, color, width, x1 + dx, y1 + dy, x2 + dx, y2 + dy, flags)

    override fun scaled(factor: Float, originX: Float, originY: Float): Shape = Shape(
        id = id,
        kind = kind,
        color = color,
        width = width,
        x1 = originX + (x1 - originX) * factor,
        y1 = originY + (y1 - originY) * factor,
        x2 = originX + (x2 - originX) * factor,
        y2 = originY + (y2 - originY) * factor,
        flags = flags,
    )

    override fun withId(newId: Long): Shape = Shape(newId, kind, color, width, x1, y1, x2, y2, flags)

    companion object {
        /** Planos cartesianos: dibujar la cuadrícula. */
        const val FLAG_GRID = 1

        /** Planos cartesianos: numerar las marcas y nombrar los ejes. */
        const val FLAG_LABELS = 2
    }
}

/** Genera identificadores únicos para los elementos nuevos. */
object InkIds {
    private val counter = AtomicLong(System.currentTimeMillis() shl 12)

    fun next(): Long = counter.incrementAndGet()
}
