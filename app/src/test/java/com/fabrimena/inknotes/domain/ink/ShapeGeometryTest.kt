package com.fabrimena.inknotes.domain.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class ShapeGeometryTest {

    private val s = ShapeGeometry.AXIS_SPACING

    private fun axes(kind: ShapeKind, flags: Int = Shape.FLAG_LABELS) =
        Shape(1L, kind, 0, 1f, 100f, 100f, 300f, 260f, flags)

    @Test
    fun `el plano de cuatro cuadrantes numera ambos lados por igual`() {
        val labels = ShapeGeometry.labels(axes(ShapeKind.AXES)).map { it.text }

        val positives = labels.filter { it.toIntOrNull()?.let { n -> n > 0 } == true }
        val negatives = labels.filter { it.startsWith("-") }
        assertEquals(positives.size, negatives.size)
        assertTrue(positives.isNotEmpty())
        assertTrue("x" in labels && "y" in labels && "0" in labels)
    }

    @Test
    fun `el primer cuadrante solo tiene numeros positivos`() {
        val labels = ShapeGeometry.labels(axes(ShapeKind.AXES_QUADRANT)).map { it.text }

        assertTrue(labels.none { it.startsWith("-") })
        assertTrue(labels.contains("1"))
    }

    @Test
    fun `sin etiquetas no hay texto`() {
        assertTrue(ShapeGeometry.labels(axes(ShapeKind.AXES, flags = 0)).isEmpty())
    }

    @Test
    fun `ajustar a la cuadricula deja el origen sobre una linea`() {
        val snapped = ShapeGeometry.snapAxesToGrid(Shape(1L, ShapeKind.AXES, 0, 1f, 103f, 97f, 251f, 230f))

        val (ox, oy) = ShapeGeometry.axesOrigin(snapped)
        assertEquals(0f, abs(ox / s - (ox / s).roundToInt()), 1e-3f)
        assertEquals(0f, abs(oy / s - (oy / s).roundToInt()), 1e-3f)
        assertEquals(148f, snapped.frame.width, 1e-3f)
    }

    @Test
    fun `las marcas del eje x no invaden las flechas`() {
        val shape = axes(ShapeKind.AXES, flags = 0)
        val lines = FlatteningSink().also { ShapeGeometry.emitOutline(shape, it) }.polylines()

        val ticks = lines.filter { it.size == 4 && it[0] == it[2] && abs(it[1] - it[3] - (-2 * ShapeGeometry.TICK)) < 1e-3f }
        assertTrue(ticks.isNotEmpty())
        for (tick in ticks) {
            assertTrue(tick[0] > shape.frame.left + 4f && tick[0] < shape.frame.right - 4f)
        }
    }

    @Test
    fun `la cuadricula solo existe si se activa`() {
        val withGrid = FlatteningSink().also { ShapeGeometry.emitGrid(axes(ShapeKind.AXES, Shape.FLAG_GRID), it) }.polylines()
        val without = FlatteningSink().also { ShapeGeometry.emitGrid(axes(ShapeKind.AXES, 0), it) }.polylines()

        assertTrue(withGrid.isNotEmpty())
        assertTrue(without.isEmpty())
    }

    @Test
    fun `las lineas casi horizontales o verticales se enderezan`() {
        assertEquals(100f to 0f, ShapeGeometry.snapLine(0f, 0f, 100f, 3f))
        assertEquals(0f to 100f, ShapeGeometry.snapLine(0f, 0f, 2f, 100f))
        assertEquals(50f to 40f, ShapeGeometry.snapLine(0f, 0f, 50f, 40f))
    }
}
