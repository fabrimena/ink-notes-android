package com.fabrimena.inknotes.domain.ink

import kotlin.math.max
import kotlin.math.min

/** Rectángulo inmutable en unidades de página (puntos PDF, 1/72 de pulgada). */
data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {

    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom

    fun intersects(other: Bounds): Boolean =
        left <= other.right && other.left <= right && top <= other.bottom && other.top <= bottom

    /** Agranda el rectángulo [amount] en cada lado (o lo achica si es negativo). */
    fun expanded(amount: Float): Bounds = Bounds(left - amount, top - amount, right + amount, bottom + amount)

    fun union(other: Bounds): Bounds =
        Bounds(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))

    companion object {
        /** Rectángulo normalizado a partir de dos esquinas cualesquiera. */
        fun of(x1: Float, y1: Float, x2: Float, y2: Float): Bounds =
            Bounds(min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2))
    }
}

/** Unión de los límites de varios elementos, o `null` si la lista está vacía. */
fun List<InkItem>.unionBounds(): Bounds? {
    if (isEmpty()) return null
    var result = this[0].bounds
    for (i in 1 until size) result = result.union(this[i].bounds)
    return result
}
