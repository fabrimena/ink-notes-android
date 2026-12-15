package com.fabrimena.inknotes.domain.ink

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Geometría de los trazos a mano.
 *
 * - **Pluma**: contorno relleno de ancho variable. Cada punto se desplaza a la izquierda y a la derecha
 *   por la mitad de su ancho (según la presión), los dos bordes se suavizan con curvas cuadráticas y los
 *   extremos se cierran con semicírculos. Así un trazo completo es una sola figura rellena, que es lo más
 *   barato de dibujar y de guardar en un PDF.
 * - **Marcador**: línea central suavizada con ancho constante; se dibuja con trazo redondo.
 */
object StrokeGeometry {

    /** Fracción del grosor base con la presión mínima. */
    const val MIN_WIDTH_RATIO = 0.35f

    /** Peso del nuevo valor en el suavizado del ancho; evita que el borde tiemble con la presión. */
    private const val WIDTH_SMOOTHING = 0.35f

    private const val PI_F = PI.toFloat()

    /** Fracción del grosor base para una presión entre 0 y 1. La curva da más respuesta a toques suaves. */
    fun pressureRatio(pressure: Float): Float {
        val p = pressure.coerceIn(0f, 1f)
        return MIN_WIDTH_RATIO + (1f - MIN_WIDTH_RATIO) * p.pow(0.6f)
    }

    /**
     * Ancho de un punto a partir del ancho del punto anterior. Se usa igual mientras se dibuja (punto
     * por punto) y al dibujar el trazo terminado, así el resultado es idéntico.
     */
    fun nextWidth(previous: Float, pressure: Float, baseWidth: Float, first: Boolean): Float {
        val target = baseWidth * pressureRatio(pressure)
        return if (first) target else previous + (target - previous) * WIDTH_SMOOTHING
    }

    /** Ancho de cada punto de un trazo terminado. */
    fun widths(stroke: Stroke): FloatArray {
        val count = stroke.pointCount
        val out = FloatArray(count)
        var previous = 0f
        for (i in 0 until count) {
            previous = nextWidth(previous, stroke.pressure(i), stroke.width, i == 0)
            out[i] = previous
        }
        return out
    }

    /** Emite la geometría completa de un trazo terminado. */
    fun emit(stroke: Stroke, sink: PathSink) {
        when (stroke.tool) {
            InkTool.PEN -> emitOutline(stroke.points, widths(stroke), stroke.pointCount, 0, stroke.pointCount - 1, sink)
            InkTool.HIGHLIGHTER -> emitCenterline(stroke.points, stroke.pointCount, 0, stroke.pointCount - 1, sink)
        }
    }

    /**
     * Contorno relleno de los puntos [from]..[to] (inclusive) de [points] (tríos x, y, presión).
     * Las normales usan los vecinos dentro de [count], aunque estén fuera del rango: así dos tramos
     * consecutivos del mismo trazo encajan sin costura.
     */
    fun emitOutline(points: FloatArray, widths: FloatArray, count: Int, from: Int, to: Int, sink: PathSink) {
        if (count <= 0 || from > to) return
        val n = to - from + 1
        val stride = Stroke.POINT_STRIDE

        if (n == 1 || isDegenerate(points, from, to)) {
            var radius = 0f
            for (i in from..to) radius = max(radius, widths[i] / 2f)
            sink.ellipse(points[from * stride], points[from * stride + 1], radius, radius)
            return
        }

        val left = FloatArray(n * 2)
        val right = FloatArray(n * 2)
        val normals = FloatArray(n * 2)
        var lastNx = 0f
        var lastNy = 1f
        var hasNormal = false
        for (k in 0 until n) {
            val i = from + k
            val prev = max(i - 1, 0)
            val next = minOf(i + 1, count - 1)
            val dx = points[next * stride] - points[prev * stride]
            val dy = points[next * stride + 1] - points[prev * stride + 1]
            val len = sqrt(dx * dx + dy * dy)
            if (len > 1e-4f) {
                lastNx = -dy / len
                lastNy = dx / len
                if (!hasNormal) {
                    // Los puntos iniciales sin dirección toman la primera dirección válida.
                    for (j in 0 until k) {
                        normals[j * 2] = lastNx
                        normals[j * 2 + 1] = lastNy
                    }
                    hasNormal = true
                }
            }
            normals[k * 2] = lastNx
            normals[k * 2 + 1] = lastNy
        }
        for (k in 0 until n) {
            val i = from + k
            val x = points[i * stride]
            val y = points[i * stride + 1]
            val half = widths[i] / 2f
            val nx = normals[k * 2]
            val ny = normals[k * 2 + 1]
            left[k * 2] = x + nx * half
            left[k * 2 + 1] = y + ny * half
            right[k * 2] = x - nx * half
            right[k * 2 + 1] = y - ny * half
        }

        // Borde izquierdo, hacia adelante.
        sink.moveTo(left[0], left[1])
        smoothForward(left, n, sink)

        // Punta final: semicírculo hacia adelante, del borde izquierdo al derecho.
        val endX = points[to * stride]
        val endY = points[to * stride + 1]
        val endRadius = widths[to] / 2f
        val endAngle = atan2(normals[(n - 1) * 2 + 1], normals[(n - 1) * 2])
        sink.arc(endX, endY, endRadius, endRadius, endAngle, -PI_F)

        // Borde derecho, de regreso.
        smoothBackward(right, n, sink)

        // Punta inicial: semicírculo hacia atrás, del borde derecho al izquierdo.
        val startX = points[from * stride]
        val startY = points[from * stride + 1]
        val startRadius = widths[from] / 2f
        val startAngle = atan2(normals[1], normals[0])
        sink.arc(startX, startY, startRadius, startRadius, startAngle + PI_F, -PI_F)
        sink.close()
    }

    /** Línea central suavizada de los puntos [from]..[to], para el marcador. */
    fun emitCenterline(points: FloatArray, count: Int, from: Int, to: Int, sink: PathSink) {
        if (count <= 0 || from > to) return
        val stride = Stroke.POINT_STRIDE
        val n = to - from + 1
        val x0 = points[from * stride]
        val y0 = points[from * stride + 1]
        sink.moveTo(x0, y0)
        when (n) {
            1 -> sink.lineTo(x0 + 0.01f, y0)
            2 -> sink.lineTo(points[to * stride], points[to * stride + 1])
            else -> {
                for (i in from + 1 until to) {
                    val x = points[i * stride]
                    val y = points[i * stride + 1]
                    val nx = points[(i + 1) * stride]
                    val ny = points[(i + 1) * stride + 1]
                    sink.quadTo(x, y, (x + nx) / 2f, (y + ny) / 2f)
                }
                sink.lineTo(points[to * stride], points[to * stride + 1])
            }
        }
    }

    /** Verdadero si todos los puntos del rango están prácticamente en el mismo lugar (un toque). */
    private fun isDegenerate(points: FloatArray, from: Int, to: Int): Boolean {
        val stride = Stroke.POINT_STRIDE
        val x0 = points[from * stride]
        val y0 = points[from * stride + 1]
        for (i in from + 1..to) {
            val dx = points[i * stride] - x0
            val dy = points[i * stride + 1] - y0
            if (dx * dx + dy * dy > 0.0025f) return false
        }
        return true
    }

    /** Recorre los pares (x, y) de [edge] con curvas que pasan por los puntos medios. */
    private fun smoothForward(edge: FloatArray, n: Int, sink: PathSink) {
        for (k in 1 until n - 1) {
            val x = edge[k * 2]
            val y = edge[k * 2 + 1]
            sink.quadTo(x, y, (x + edge[(k + 1) * 2]) / 2f, (y + edge[(k + 1) * 2 + 1]) / 2f)
        }
        sink.lineTo(edge[(n - 1) * 2], edge[(n - 1) * 2 + 1])
    }

    private fun smoothBackward(edge: FloatArray, n: Int, sink: PathSink) {
        for (k in n - 2 downTo 1) {
            val x = edge[k * 2]
            val y = edge[k * 2 + 1]
            sink.quadTo(x, y, (x + edge[(k - 1) * 2]) / 2f, (y + edge[(k - 1) * 2 + 1]) / 2f)
        }
        sink.lineTo(edge[0], edge[1])
    }
}
