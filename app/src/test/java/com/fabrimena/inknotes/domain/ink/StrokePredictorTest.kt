package com.fabrimena.inknotes.domain.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class StrokePredictorTest {

    private val out = FloatArray(2)

    @Test
    fun `a velocidad constante predice hacia adelante`() {
        val predictor = StrokePredictor(horizonMs = 10f)
        for (i in 0..5) predictor.add(i * 4f, 0f, i * 4L) // 1 px/ms

        assertTrue(predictor.predict(out, maxDistance = 100f))
        assertEquals(30f, out[0], 0.01f)
        assertEquals(0f, out[1], 0.01f)
    }

    @Test
    fun `con el lapiz quieto no predice`() {
        val predictor = StrokePredictor()
        for (i in 0..5) predictor.add(10f, 10f, i * 4L)

        assertFalse(predictor.predict(out, maxDistance = 20f))
    }

    @Test
    fun `la distancia predicha tiene limite`() {
        val predictor = StrokePredictor(horizonMs = 10f)
        for (i in 0..5) predictor.add(i * 40f, i * 40f, i * 4L)

        assertTrue(predictor.predict(out, maxDistance = 12f))
        assertEquals(12f, hypot(out[0] - 200f, out[1] - 200f), 0.01f)
    }

    @Test
    fun `con pocos puntos no predice`() {
        val predictor = StrokePredictor()
        predictor.add(0f, 0f, 0L)
        predictor.add(5f, 0f, 4L)

        assertFalse(predictor.predict(out, maxDistance = 20f))
    }
}
