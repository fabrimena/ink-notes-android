package com.fabrimena.inknotes.domain.ink

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InkCodecTest {

    private val stroke = Stroke(
        id = 42L,
        tool = InkTool.HIGHLIGHTER,
        color = 0xFFFFEB3B.toInt(),
        width = 12.5f,
        points = floatArrayOf(1f, 2f, 0.5f, 3f, 4f, 0.75f, 5.5f, 6.25f, 1f),
    )
    private val shape = Shape(
        id = 7L,
        kind = ShapeKind.AXES,
        color = 0xFF1E88E5.toInt(),
        width = 1.2f,
        x1 = 10f,
        y1 = 20f,
        x2 = 210f,
        y2 = 180f,
        flags = Shape.FLAG_GRID or Shape.FLAG_LABELS,
    )

    @Test
    fun `los trazos y figuras sobreviven a la ida y vuelta`() {
        val decoded = InkCodec.decode(InkCodec.encode(listOf(stroke, shape)))

        assertEquals(2, decoded.size)
        val s = decoded[0] as Stroke
        assertEquals(stroke.id, s.id)
        assertEquals(stroke.tool, s.tool)
        assertEquals(stroke.color, s.color)
        assertEquals(stroke.width, s.width, 0f)
        assertArrayEquals(stroke.points, s.points, 0f)

        val f = decoded[1] as Shape
        assertEquals(shape.id, f.id)
        assertEquals(shape.kind, f.kind)
        assertEquals(shape.color, f.color)
        assertEquals(shape.x2, f.x2, 0f)
        assertEquals(shape.flags, f.flags)
        assertTrue(f.hasGrid && f.hasLabels)
    }

    @Test
    fun `una pagina vacia se codifica y decodifica sin elementos`() {
        assertTrue(InkCodec.decode(InkCodec.encode(emptyList())).isEmpty())
    }

    @Test
    fun `un archivo truncado conserva los elementos completos`() {
        val bytes = InkCodec.encode(listOf(shape, stroke))
        val truncated = bytes.copyOf(bytes.size - 5)

        val decoded = InkCodec.decode(truncated)

        assertEquals(1, decoded.size)
        assertTrue(decoded[0] is Shape)
    }

    @Test
    fun `un archivo ajeno se ignora`() {
        assertTrue(InkCodec.decode(ByteArray(64) { 7 }).isEmpty())
        assertTrue(InkCodec.decode(ByteArray(3)).isEmpty())
    }
}
