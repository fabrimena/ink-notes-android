package com.fabrimena.inknotes.domain.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HitTestTest {

    private val horizontal = Stroke(1L, InkTool.PEN, 0, 2f, floatArrayOf(0f, 0f, 1f, 50f, 0f, 1f, 100f, 0f, 1f))
    private val square = floatArrayOf(-10f, -10f, 110f, -10f, 110f, 10f, -10f, 10f)

    @Test
    fun `distancia al segmento usa el punto mas cercano`() {
        assertEquals(25f, HitTest.distanceToSegmentSq(5f, 5f, 0f, 0f, 10f, 0f), 1e-5f)
        assertEquals(25f, HitTest.distanceToSegmentSq(-5f, 0f, 0f, 0f, 10f, 0f), 1e-5f)
        assertEquals(4f, HitTest.distanceToSegmentSq(2f, 0f, 0f, 0f, 0f, 0f), 1e-5f)
    }

    @Test
    fun `el borrador toca el trazo considerando su grosor`() {
        assertTrue(HitTest.hitsCircle(horizontal, 50f, 3f, 2.5f))
        assertFalse(HitTest.hitsCircle(horizontal, 50f, 6f, 2.5f))
    }

    @Test
    fun `el borrador toca el borde de un rectangulo pero no su interior`() {
        val rect = Shape(2L, ShapeKind.RECTANGLE, 0, 1f, 0f, 0f, 100f, 100f)

        assertTrue(HitTest.hitsCircle(rect, 100f, 50f, 2f))
        assertFalse(HitTest.hitsCircle(rect, 50f, 50f, 2f))
    }

    @Test
    fun `punto en poligono`() {
        assertTrue(HitTest.pointInPolygon(50f, 0f, square))
        assertFalse(HitTest.pointInPolygon(50f, 20f, square))
        assertFalse(HitTest.pointInPolygon(0f, 0f, floatArrayOf(0f, 0f, 1f, 1f)))
    }

    @Test
    fun `el lazo selecciona lo que rodea en su mayoria`() {
        val bounds = HitTest.polygonBounds(square)
        val half = Stroke(3L, InkTool.PEN, 0, 1f, floatArrayOf(0f, 0f, 1f, 100f, 0f, 1f, 200f, 0f, 1f, 300f, 0f, 1f))

        assertTrue(HitTest.insideLasso(horizontal, square, bounds))
        assertFalse(HitTest.insideLasso(half, square, bounds))
    }
}
