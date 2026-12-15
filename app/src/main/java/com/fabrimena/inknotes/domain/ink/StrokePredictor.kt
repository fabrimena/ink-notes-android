package com.fabrimena.inknotes.domain.ink

import kotlin.math.sqrt

/**
 * Predicción del siguiente punto del lápiz.
 *
 * Entre que el lápiz toca la pantalla y el cuadro aparece pasan varios milisegundos. Dibujar un pequeño
 * tramo extrapolado con la velocidad reciente hace que la tinta parezca salir pegada a la punta. El
 * tramo predicho nunca se guarda: se reemplaza en cada cuadro por los puntos reales.
 */
class StrokePredictor(
    /** Cuánto adelantarse, en milisegundos (un poco más de un cuadro a 120 Hz). */
    private val horizonMs: Float = 11f,
) {
    private val xs = FloatArray(CAPACITY)
    private val ys = FloatArray(CAPACITY)
    private val ts = LongArray(CAPACITY)
    private var count = 0
    private var head = 0

    fun reset() {
        count = 0
        head = 0
    }

    /** Registra un punto real. [timeMs] es el tiempo del evento en milisegundos. */
    fun add(x: Float, y: Float, timeMs: Long) {
        xs[head] = x
        ys[head] = y
        ts[head] = timeMs
        head = (head + 1) % CAPACITY
        if (count < CAPACITY) count++
    }

    /**
     * Escribe en [out] (x, y) el punto predicho y devuelve verdadero, o falso si no hay suficiente
     * información o el lápiz está casi quieto. La distancia predicha nunca pasa de [maxDistance].
     */
    fun predict(out: FloatArray, maxDistance: Float): Boolean {
        if (count < 3) return false
        val last = index(0)
        var base = -1
        for (back in 1 until count) {
            val i = index(back)
            base = i
            if (ts[last] - ts[i] >= MIN_WINDOW_MS) break
        }
        val dt = (ts[last] - ts[base]).toFloat()
        if (dt <= 0f || dt > MAX_WINDOW_MS) return false
        val vx = (xs[last] - xs[base]) / dt
        val vy = (ys[last] - ys[base]) / dt
        var px = vx * horizonMs
        var py = vy * horizonMs
        val dist = sqrt(px * px + py * py)
        if (dist < MIN_DISTANCE_FRACTION * maxDistance) return false
        if (dist > maxDistance) {
            px *= maxDistance / dist
            py *= maxDistance / dist
        }
        out[0] = xs[last] + px
        out[1] = ys[last] + py
        return true
    }

    /** Índice del punto registrado hace [back] puntos (0 = el último). */
    private fun index(back: Int): Int = (head - 1 - back + CAPACITY * 2) % CAPACITY

    private companion object {
        const val CAPACITY = 8
        const val MIN_WINDOW_MS = 8L
        const val MAX_WINDOW_MS = 60L
        const val MIN_DISTANCE_FRACTION = 0.02f
    }
}
