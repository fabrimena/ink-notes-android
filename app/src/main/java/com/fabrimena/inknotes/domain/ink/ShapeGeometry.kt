package com.fabrimena.inknotes.domain.ink

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Texto que acompaña a una figura (números y nombres de los ejes). */
data class ShapeLabel(val text: String, val x: Float, val y: Float, val size: Float, val align: Align) {
    enum class Align { LEFT, CENTER, RIGHT }
}

/**
 * Geometría de las figuras, en unidades de página. Las tres partes se dibujan con estilos distintos:
 * [emitOutline] con el color y grosor de la figura, [emitGrid] con una línea tenue y [labels] como texto.
 */
object ShapeGeometry {

    /** Separación entre marcas de los planos cartesianos: 5 mm, igual que la plantilla cuadriculada. */
    const val AXIS_SPACING = 14.173228f

    /** Media longitud de las marcas de los ejes. */
    const val TICK = 2.6f

    const val LABEL_SIZE = 6f

    /** Espacio entre el borde y el origen del primer cuadrante, para que quepan los números. */
    const val QUADRANT_MARGIN = 14f

    private const val ARROW_ANGLE = 0.47f // ~27°

    fun arrowHeadLength(width: Float): Float = max(5f, width * 3.5f)

    private fun axisArrowLength(width: Float): Float = max(4.5f, width * 3f)

    /** Origen del plano cartesiano (centro o esquina inferior izquierda con margen). */
    fun axesOrigin(shape: Shape): Pair<Float, Float> {
        val f = shape.frame
        return if (shape.kind == ShapeKind.AXES_QUADRANT) {
            (f.left + QUADRANT_MARGIN) to (f.bottom - QUADRANT_MARGIN)
        } else {
            f.centerX to f.centerY
        }
    }

    /**
     * Desplaza el rectángulo de un plano cartesiano para que el origen caiga sobre la cuadrícula de la
     * página. Así los ejes coinciden con las líneas de la plantilla cuadriculada.
     */
    fun snapAxesToGrid(shape: Shape): Shape {
        if (!shape.kind.isAxes) return shape
        val (ox, oy) = axesOrigin(shape)
        val dx = (ox / AXIS_SPACING).roundToInt() * AXIS_SPACING - ox
        val dy = (oy / AXIS_SPACING).roundToInt() * AXIS_SPACING - oy
        return shape.translated(dx, dy)
    }

    /** Partes que se trazan con el color y el grosor de la figura. */
    fun emitOutline(shape: Shape, sink: PathSink) {
        val f = shape.frame
        when (shape.kind) {
            ShapeKind.LINE -> {
                sink.moveTo(shape.x1, shape.y1)
                sink.lineTo(shape.x2, shape.y2)
            }

            ShapeKind.ARROW -> {
                sink.moveTo(shape.x1, shape.y1)
                sink.lineTo(shape.x2, shape.y2)
                arrowHead(sink, shape.x1, shape.y1, shape.x2, shape.y2, arrowHeadLength(shape.width))
            }

            ShapeKind.RECTANGLE -> {
                sink.moveTo(f.left, f.top)
                sink.lineTo(f.right, f.top)
                sink.lineTo(f.right, f.bottom)
                sink.lineTo(f.left, f.bottom)
                sink.close()
            }

            ShapeKind.ELLIPSE -> sink.ellipse(f.centerX, f.centerY, f.width / 2f, f.height / 2f)

            ShapeKind.TRIANGLE -> {
                sink.moveTo(f.centerX, f.top)
                sink.lineTo(f.right, f.bottom)
                sink.lineTo(f.left, f.bottom)
                sink.close()
            }

            ShapeKind.AXES -> emitFullAxes(shape, f, sink)
            ShapeKind.AXES_QUADRANT -> emitQuadrantAxes(shape, f, sink)
        }
    }

    /** Cuadrícula tenue de los planos cartesianos (si la figura la tiene activada). */
    fun emitGrid(shape: Shape, sink: PathSink) {
        if (!shape.kind.isAxes || !shape.hasGrid) return
        val f = shape.frame
        val (ox, oy) = axesOrigin(shape)
        val s = AXIS_SPACING
        if (shape.kind == ShapeKind.AXES) {
            forEachOffset(ox, f.left, f.right) { x ->
                sink.moveTo(x, f.top)
                sink.lineTo(x, f.bottom)
            }
            forEachOffset(oy, f.top, f.bottom) { y ->
                sink.moveTo(f.left, y)
                sink.lineTo(f.right, y)
            }
        } else {
            var x = ox + s
            while (x <= f.right + 0.01f) {
                sink.moveTo(x, oy)
                sink.lineTo(x, f.top)
                x += s
            }
            var y = oy - s
            while (y >= f.top - 0.01f) {
                sink.moveTo(ox, y)
                sink.lineTo(f.right, y)
                y -= s
            }
        }
    }

    /** Números de las marcas y nombres de los ejes (si la figura los tiene activados). */
    fun labels(shape: Shape): List<ShapeLabel> {
        if (!shape.kind.isAxes || !shape.hasLabels) return emptyList()
        val f = shape.frame
        val (ox, oy) = axesOrigin(shape)
        val arrow = axisArrowLength(shape.width)
        val size = LABEL_SIZE
        val result = ArrayList<ShapeLabel>()
        val belowAxis = oy + TICK + size + 0.5f

        // Eje x
        forEachTick(ox, f.right - arrow, AXIS_SPACING) { k, x -> result += ShapeLabel("$k", x, belowAxis, size, ShapeLabel.Align.CENTER) }
        // Eje y (hacia arriba son positivos)
        forEachTick(-oy, -(f.top + arrow), AXIS_SPACING) { k, negY ->
            result += ShapeLabel("$k", ox - TICK - 1.5f, -negY + size * 0.35f, size, ShapeLabel.Align.RIGHT)
        }
        if (shape.kind == ShapeKind.AXES) {
            forEachTick(-ox, -(f.left + arrow), AXIS_SPACING) { k, negX ->
                result += ShapeLabel("-$k", -negX, belowAxis, size, ShapeLabel.Align.CENTER)
            }
            forEachTick(oy, f.bottom - arrow, AXIS_SPACING) { k, y ->
                result += ShapeLabel("-$k", ox - TICK - 1.5f, y + size * 0.35f, size, ShapeLabel.Align.RIGHT)
            }
        }
        result += ShapeLabel("0", ox - 2f, belowAxis, size, ShapeLabel.Align.RIGHT)
        result += ShapeLabel("x", f.right, oy - TICK - 2f, size + 1f, ShapeLabel.Align.RIGHT)
        result += ShapeLabel("y", ox + TICK + 2f, f.top + size, size + 1f, ShapeLabel.Align.LEFT)
        return result
    }

    private fun emitFullAxes(shape: Shape, f: Bounds, sink: PathSink) {
        val (ox, oy) = axesOrigin(shape)
        val arrow = axisArrowLength(shape.width)
        // Ejes con flecha en ambos extremos.
        sink.moveTo(f.left, oy)
        sink.lineTo(f.right, oy)
        arrowHead(sink, f.left, oy, f.right, oy, arrow)
        arrowHead(sink, f.right, oy, f.left, oy, arrow)
        sink.moveTo(ox, f.bottom)
        sink.lineTo(ox, f.top)
        arrowHead(sink, ox, f.bottom, ox, f.top, arrow)
        arrowHead(sink, ox, f.top, ox, f.bottom, arrow)

        forEachTick(ox, f.right - arrow, AXIS_SPACING) { _, x -> vTick(sink, x, oy) }
        forEachTick(-ox, -(f.left + arrow), AXIS_SPACING) { _, negX -> vTick(sink, -negX, oy) }
        forEachTick(oy, f.bottom - arrow, AXIS_SPACING) { _, y -> hTick(sink, ox, y) }
        forEachTick(-oy, -(f.top + arrow), AXIS_SPACING) { _, negY -> hTick(sink, ox, -negY) }
    }

    private fun emitQuadrantAxes(shape: Shape, f: Bounds, sink: PathSink) {
        val (ox, oy) = axesOrigin(shape)
        val arrow = axisArrowLength(shape.width)
        val tail = TICK * 1.5f
        sink.moveTo(ox - tail, oy)
        sink.lineTo(f.right, oy)
        arrowHead(sink, ox, oy, f.right, oy, arrow)
        sink.moveTo(ox, oy + tail)
        sink.lineTo(ox, f.top)
        arrowHead(sink, ox, oy, ox, f.top, arrow)

        forEachTick(ox, f.right - arrow, AXIS_SPACING) { _, x -> vTick(sink, x, oy) }
        forEachTick(-oy, -(f.top + arrow), AXIS_SPACING) { _, negY -> hTick(sink, ox, -negY) }
    }

    private fun vTick(sink: PathSink, x: Float, y: Float) {
        sink.moveTo(x, y - TICK)
        sink.lineTo(x, y + TICK)
    }

    private fun hTick(sink: PathSink, x: Float, y: Float) {
        sink.moveTo(x - TICK, y)
        sink.lineTo(x + TICK, y)
    }

    /**
     * Llama a [action] con k = 1, 2, … y la posición origin + k·step mientras no pase de [limit].
     * Para recorrer hacia valores menores se niegan origen y límite.
     */
    private inline fun forEachTick(origin: Float, limit: Float, step: Float, action: (Int, Float) -> Unit) {
        if (limit <= origin) return
        val count = floor((limit - origin) / step - 0.25f).toInt()
        for (k in 1..count) action(k, origin + k * step)
    }

    /** Posiciones origin ± k·spacing (k ≥ 1) dentro del intervalo abierto (min, max). */
    private inline fun forEachOffset(origin: Float, min: Float, max: Float, action: (Float) -> Unit) {
        var v = origin + AXIS_SPACING
        while (v < max - 0.01f) {
            action(v)
            v += AXIS_SPACING
        }
        v = origin - AXIS_SPACING
        while (v > min + 0.01f) {
            action(v)
            v -= AXIS_SPACING
        }
    }

    /** Punta de flecha abierta en (toX, toY) para el segmento que viene desde (fromX, fromY). */
    private fun arrowHead(sink: PathSink, fromX: Float, fromY: Float, toX: Float, toY: Float, length: Float) {
        val len = hypot(toX - fromX, toY - fromY)
        if (len < 1e-3f) return
        val angle = atan2(toY - fromY, toX - fromX)
        val head = minOf(length, len * 0.5f)
        sink.moveTo(toX - head * cos(angle - ARROW_ANGLE), toY - head * sin(angle - ARROW_ANGLE))
        sink.lineTo(toX, toY)
        sink.lineTo(toX - head * cos(angle + ARROW_ANGLE), toY - head * sin(angle + ARROW_ANGLE))
    }

    /** Ajusta una línea a horizontal o vertical si está a menos de [toleranceDeg] grados. */
    fun snapLine(x1: Float, y1: Float, x2: Float, y2: Float, toleranceDeg: Float = 4f): Pair<Float, Float> {
        val dx = x2 - x1
        val dy = y2 - y1
        val angle = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
        val a = abs(angle)
        return when {
            a < toleranceDeg || a > 180f - toleranceDeg -> x2 to y1
            abs(a - 90f) < toleranceDeg -> x1 to y2
            else -> x2 to y2
        }
    }
}
