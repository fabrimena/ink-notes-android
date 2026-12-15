package com.fabrimena.inknotes.domain.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateGeometryTest {

    @Test
    fun `la hoja rayada tiene renglones dentro de la pagina y margen`() {
        val lines = TemplateGeometry.lines(PageTemplate.LINED, 612f, 792f)

        assertEquals(0, lines.size % 4)
        assertTrue(lines.size / 4 > 20)
        for (i in 0 until lines.size / 4) assertTrue(lines[i * 4 + 1] < 792f)
        assertTrue(TemplateGeometry.marginLine(PageTemplate.LINED, 792f) != null)
        assertNull(TemplateGeometry.marginLine(PageTemplate.GRID, 792f))
    }

    @Test
    fun `la cuadricula no dibuja lineas en el borde`() {
        val lines = TemplateGeometry.lines(PageTemplate.GRID, 612f, 792f)

        for (i in 0 until lines.size / 4) {
            val x0 = lines[i * 4]
            val y0 = lines[i * 4 + 1]
            assertTrue(x0 < 612f && y0 < 792f)
        }
    }

    @Test
    fun `las plantillas sin lineas devuelven listas vacias`() {
        assertEquals(0, TemplateGeometry.lines(PageTemplate.BLANK, 612f, 792f).size)
        assertEquals(0, TemplateGeometry.dots(PageTemplate.GRID, 612f, 792f).size)
        assertTrue(TemplateGeometry.dots(PageTemplate.DOTS, 612f, 792f).isNotEmpty())
    }
}
