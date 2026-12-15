package com.fabrimena.inknotes.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfCoordinatesTest {

    // CropBox desplazado a propósito: (10, 20) - (210, 320), 200 × 300 puntos.
    private val left = 10f
    private val bottom = 20f
    private val right = 210f
    private val top = 320f

    private fun map(rotation: Int, u: Float, v: Float): Pair<Float, Float> =
        PdfCoordinates.apply(PdfCoordinates.displayToPdfMatrix(rotation, left, bottom, right, top), u, v)

    @Test
    fun `sin rotacion la esquina superior izquierda visible es la superior izquierda del pdf`() {
        assertEquals(left to top, map(0, 0f, 0f))
        assertEquals(right to bottom, map(0, 200f, 300f))
    }

    @Test
    fun `rotada 90 grados la esquina superior izquierda visible es la inferior izquierda del pdf`() {
        // Visible: 300 × 200.
        assertEquals(left to bottom, map(90, 0f, 0f))
        assertEquals(left to top, map(90, 300f, 0f))
        assertEquals(right to bottom, map(90, 0f, 200f))
    }

    @Test
    fun `rotada 180 grados se invierten ambos ejes`() {
        assertEquals(right to bottom, map(180, 0f, 0f))
        assertEquals(left to top, map(180, 200f, 300f))
    }

    @Test
    fun `rotada 270 grados la esquina superior izquierda visible es la superior derecha del pdf`() {
        assertEquals(right to top, map(270, 0f, 0f))
        assertEquals(left to top, map(270, 0f, 200f))
        assertEquals(right to bottom, map(270, 300f, 0f))
    }

    @Test
    fun `la rotacion se normaliza`() {
        assertEquals(270, PdfCoordinates.normalizeRotation(-90))
        assertEquals(90, PdfCoordinates.normalizeRotation(450))
        assertEquals(0, PdfCoordinates.normalizeRotation(360))
        assertEquals(300f to 200f, PdfCoordinates.displaySize(90, 200f, 300f))
    }
}
