package com.fabrimena.inknotes.domain.ink

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Destino de una geometría. La misma descripción de un trazo o figura alimenta el `Path` de Android
 * (pantalla), el flujo de contenido de PDF (exportación) y las polilíneas de las pruebas de contacto.
 */
interface PathSink {
    fun moveTo(x: Float, y: Float)
    fun lineTo(x: Float, y: Float)
    fun quadTo(cx: Float, cy: Float, x: Float, y: Float)
    fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float)
    fun close()
}

private const val HALF_PI = (PI / 2).toFloat()

/**
 * Arco elíptico con curvas de Bézier cúbicas de hasta 90°. El punto actual debe ser el inicio del arco.
 * Los ángulos van en radianes y crecen en el mismo sentido que (cos, sin) con el eje y hacia abajo.
 */
fun PathSink.arc(cx: Float, cy: Float, rx: Float, ry: Float, startAngle: Float, sweepAngle: Float) {
    val segments = ceil(abs(sweepAngle) / HALF_PI - 1e-4f).toInt().coerceAtLeast(1)
    val delta = sweepAngle / segments
    val k = 4f / 3f * tan(delta / 4f)
    var angle = startAngle
    repeat(segments) {
        val next = angle + delta
        val cos1 = cos(angle)
        val sin1 = sin(angle)
        val cos2 = cos(next)
        val sin2 = sin(next)
        cubicTo(
            cx + rx * (cos1 - k * sin1), cy + ry * (sin1 + k * cos1),
            cx + rx * (cos2 + k * sin2), cy + ry * (sin2 - k * cos2),
            cx + rx * cos2, cy + ry * sin2,
        )
        angle = next
    }
}

/** Elipse cerrada completa. */
fun PathSink.ellipse(cx: Float, cy: Float, rx: Float, ry: Float) {
    moveTo(cx + rx, cy)
    arc(cx, cy, rx, ry, 0f, (2 * PI).toFloat())
    close()
}

/**
 * Convierte la geometría en polilíneas (pares x, y). Las curvas se aproximan con segmentos rectos;
 * es suficiente para decidir si el borrador o el lazo tocan un elemento.
 */
class FlatteningSink(private val curveSegments: Int = 8) : PathSink {

    private val finished = ArrayList<FloatArray>()
    private var current = FloatList()
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f

    override fun moveTo(x: Float, y: Float) {
        flush()
        current.add(x, y)
        startX = x
        startY = y
        lastX = x
        lastY = y
    }

    override fun lineTo(x: Float, y: Float) {
        current.add(x, y)
        lastX = x
        lastY = y
    }

    override fun quadTo(cx: Float, cy: Float, x: Float, y: Float) {
        val x0 = lastX
        val y0 = lastY
        for (i in 1..curveSegments) {
            val t = i.toFloat() / curveSegments
            val u = 1 - t
            lineTo(u * u * x0 + 2 * u * t * cx + t * t * x, u * u * y0 + 2 * u * t * cy + t * t * y)
        }
    }

    override fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float) {
        val x0 = lastX
        val y0 = lastY
        for (i in 1..curveSegments) {
            val t = i.toFloat() / curveSegments
            val u = 1 - t
            val a = u * u * u
            val b = 3 * u * u * t
            val c = 3 * u * t * t
            val d = t * t * t
            lineTo(a * x0 + b * c1x + c * c2x + d * x, a * y0 + b * c1y + c * c2y + d * y)
        }
    }

    override fun close() {
        lineTo(startX, startY)
        flush()
    }

    fun polylines(): List<FloatArray> {
        flush()
        return finished
    }

    private fun flush() {
        if (current.size >= 2) finished += current.toArray()
        current = FloatList()
    }

    private class FloatList {
        private var data = FloatArray(32)
        var size = 0
            private set

        fun add(x: Float, y: Float) {
            if (size + 2 > data.size) data = data.copyOf(data.size * 2)
            data[size++] = x
            data[size++] = y
        }

        fun toArray(): FloatArray = data.copyOf(size)
    }
}
