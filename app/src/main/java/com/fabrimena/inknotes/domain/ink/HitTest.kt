package com.fabrimena.inknotes.domain.ink

import kotlin.math.max
import kotlin.math.min

/** Pruebas de contacto para el borrador, la selección con el lazo y los toques. */
object HitTest {

    /** Distancia al cuadrado del punto (px, py) al segmento (ax, ay)-(bx, by). */
    fun distanceToSegmentSq(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        val t = if (lenSq < 1e-8f) 0f else (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        val cx = ax + t * dx - px
        val cy = ay + t * dy - py
        return cx * cx + cy * cy
    }

    /** Verdadero si un círculo de radio [radius] en ([cx], [cy]) toca el elemento. */
    fun hitsCircle(item: InkItem, cx: Float, cy: Float, radius: Float): Boolean {
        if (!item.bounds.expanded(radius).contains(cx, cy)) return false
        return when (item) {
            is Stroke -> strokeHitsCircle(item, cx, cy, radius)
            is Shape -> polylinesHitCircle(item.polylines, cx, cy, radius + item.width / 2f)
        }
    }

    private fun strokeHitsCircle(stroke: Stroke, cx: Float, cy: Float, radius: Float): Boolean {
        val n = stroke.pointCount
        val reach = radius + stroke.width / 2f
        val reachSq = reach * reach
        if (n == 1) {
            val dx = stroke.x(0) - cx
            val dy = stroke.y(0) - cy
            return dx * dx + dy * dy <= reachSq
        }
        for (i in 1 until n) {
            if (distanceToSegmentSq(cx, cy, stroke.x(i - 1), stroke.y(i - 1), stroke.x(i), stroke.y(i)) <= reachSq) {
                return true
            }
        }
        return false
    }

    private fun polylinesHitCircle(polylines: List<FloatArray>, cx: Float, cy: Float, reach: Float): Boolean {
        val reachSq = reach * reach
        for (line in polylines) {
            val points = line.size / 2
            if (points == 1) {
                val dx = line[0] - cx
                val dy = line[1] - cy
                if (dx * dx + dy * dy <= reachSq) return true
                continue
            }
            for (i in 1 until points) {
                if (distanceToSegmentSq(cx, cy, line[i * 2 - 2], line[i * 2 - 1], line[i * 2], line[i * 2 + 1]) <= reachSq) {
                    return true
                }
            }
        }
        return false
    }

    /** Regla par-impar: verdadero si (x, y) está dentro del polígono de pares (x, y). */
    fun pointInPolygon(x: Float, y: Float, polygon: FloatArray): Boolean {
        val n = polygon.size / 2
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = polygon[i * 2]
            val yi = polygon[i * 2 + 1]
            val xj = polygon[j * 2]
            val yj = polygon[j * 2 + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** Límites del polígono, para descartar rápido los elementos lejanos. */
    fun polygonBounds(polygon: FloatArray): Bounds {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var i = 0
        while (i < polygon.size) {
            minX = min(minX, polygon[i])
            maxX = max(maxX, polygon[i])
            minY = min(minY, polygon[i + 1])
            maxY = max(maxY, polygon[i + 1])
            i += 2
        }
        return Bounds(minX, minY, maxX, maxY)
    }

    /**
     * Un elemento queda seleccionado por el lazo si la mayoría de sus puntos (muestreados) están dentro.
     * Exigir la mayoría y no todos permite rodear un trazo sin tener que ser exacto.
     */
    fun insideLasso(item: InkItem, polygon: FloatArray, polygonBounds: Bounds): Boolean {
        if (!item.bounds.intersects(polygonBounds)) return false
        val samples = ArrayList<Float>(64)
        when (item) {
            is Stroke -> {
                val n = item.pointCount
                val step = max(1, n / MAX_SAMPLES)
                var i = 0
                while (i < n) {
                    samples += item.x(i)
                    samples += item.y(i)
                    i += step
                }
            }

            is Shape -> for (line in item.polylines) {
                val points = line.size / 2
                val step = max(1, points / 8)
                var i = 0
                while (i < points) {
                    samples += line[i * 2]
                    samples += line[i * 2 + 1]
                    i += step
                }
            }
        }
        if (samples.isEmpty()) return false
        var inside = 0
        val total = samples.size / 2
        for (k in 0 until total) {
            if (pointInPolygon(samples[k * 2], samples[k * 2 + 1], polygon)) inside++
        }
        return inside >= total * LASSO_FRACTION
    }

    private const val MAX_SAMPLES = 48
    private const val LASSO_FRACTION = 0.6f
}
