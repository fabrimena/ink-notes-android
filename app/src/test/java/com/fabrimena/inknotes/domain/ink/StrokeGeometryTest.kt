package com.fabrimena.inknotes.domain.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class StrokeGeometryTest {

    private fun pen(vararg xyp: Float, width: Float = 2f) =
        Stroke(1L, InkTool.PEN, 0xFF000000.toInt(), width, xyp)

    private fun outlinePoints(stroke: Stroke): List<FloatArray> =
        FlatteningSink().also { StrokeGeometry.emit(stroke, it) }.polylines()

    @Test
    fun `la presion aumenta el ancho sin pasar del grosor base`() {
        var previous = 0f
        for (step in 0..10) {
            val ratio = StrokeGeometry.pressureRatio(step / 10f)
            assertTrue(ratio >= previous)
            previous = ratio
        }
        assertEquals(StrokeGeometry.MIN_WIDTH_RATIO, StrokeGeometry.pressureRatio(0f), 1e-6f)
        assertEquals(1f, StrokeGeometry.pressureRatio(1f), 1e-6f)
        assertEquals(1f, StrokeGeometry.pressureRatio(3f), 1e-6f)
    }

    @Test
    fun `el contorno de la pluma queda dentro de los limites del trazo`() {
        val stroke = pen(0f, 0f, 0.5f, 10f, 5f, 0.8f, 20f, 0f, 1f, 30f, 8f, 0.3f, 40f, 2f, 0.6f)
        val bounds = stroke.bounds.expanded(0.01f)

        val lines = outlinePoints(stroke)

        assertEquals(1, lines.size)
        val outline = lines[0]
        for (i in 0 until outline.size / 2) {
            assertTrue("punto fuera: ${outline[i * 2]}, ${outline[i * 2 + 1]}", bounds.contains(outline[i * 2], outline[i * 2 + 1]))
        }
        // El contorno es cerrado.
        assertEquals(outline[0], outline[outline.size - 2], 1e-4f)
        assertEquals(outline[1], outline[outline.size - 1], 1e-4f)
    }

    @Test
    fun `un toque de la pluma es un punto redondo del ancho del trazo`() {
        val stroke = pen(50f, 50f, 1f, width = 4f)

        val outline = outlinePoints(stroke)[0]

        for (i in 0 until outline.size / 2) {
            assertEquals(2f, hypot(outline[i * 2] - 50f, outline[i * 2 + 1] - 50f), 0.02f)
        }
    }

    @Test
    fun `el ancho incremental coincide con el del trazo terminado`() {
        val stroke = pen(0f, 0f, 0.1f, 1f, 1f, 0.9f, 2f, 2f, 0.4f, 3f, 3f, 1f)
        val full = StrokeGeometry.widths(stroke)

        var previous = 0f
        for (i in 0 until stroke.pointCount) {
            previous = StrokeGeometry.nextWidth(previous, stroke.pressure(i), stroke.width, i == 0)
            assertEquals(full[i], previous, 0f)
        }
    }

    @Test
    fun `el marcador emite una linea abierta que pasa por los extremos`() {
        val stroke = Stroke(2L, InkTool.HIGHLIGHTER, 0, 10f, floatArrayOf(0f, 0f, 1f, 10f, 0f, 1f, 20f, 5f, 1f))

        val line = outlinePoints(stroke)[0]

        assertEquals(0f, line[0], 0f)
        assertEquals(0f, line[1], 0f)
        assertEquals(20f, line[line.size - 2], 1e-4f)
        assertEquals(5f, line[line.size - 1], 1e-4f)
    }
}
