package com.fabrimena.inknotes.domain.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class InkDocumentTest {

    private fun stroke(id: Long) = Stroke(id, InkTool.PEN, 0, 1f, floatArrayOf(id.toFloat(), 0f, 1f))

    private fun document(vararg items: InkItem) =
        InkDocument(listOf(InkPage(1L, null, PageTemplate.BLANK, 612f, 792f, items.toList())))

    @Test
    fun `agregar, deshacer y rehacer`() {
        val doc = document()
        val a = stroke(1)

        doc.addItems(1L, listOf(a))
        assertEquals(listOf(a), doc.page(1L)!!.items)
        assertTrue(doc.canUndo)

        doc.undo()
        assertTrue(doc.page(1L)!!.items.isEmpty())
        assertTrue(doc.canRedo)

        doc.redo()
        assertEquals(listOf(a), doc.page(1L)!!.items)
    }

    @Test
    fun `deshacer un borrado devuelve los elementos a su posicion`() {
        val a = stroke(1)
        val b = stroke(2)
        val c = stroke(3)
        val d = stroke(4)
        val doc = document(a, b, c, d)

        doc.removeItems(1L, listOf(d, b))
        assertEquals(listOf(a, c), doc.page(1L)!!.items)

        doc.undo()
        assertEquals(listOf(a, b, c, d), doc.page(1L)!!.items)
    }

    @Test
    fun `un gesto del borrador se deshace de una sola vez`() {
        val a = stroke(1)
        val b = stroke(2)
        val c = stroke(3)
        val doc = document(a, b, c)

        val first = doc.removeWithoutHistory(1L, listOf(b))
        val second = doc.removeWithoutHistory(1L, listOf(a))
        doc.record(
            InkEdit.Composite(listOf(InkEdit.RemoveItems(1L, first), InkEdit.RemoveItems(1L, second))),
        )
        assertEquals(listOf(c), doc.page(1L)!!.items)

        doc.undo()
        assertEquals(listOf(a, b, c), doc.page(1L)!!.items)

        doc.redo()
        assertEquals(listOf(c), doc.page(1L)!!.items)
    }

    @Test
    fun `mover reemplaza en el mismo lugar`() {
        val a = stroke(1)
        val b = stroke(2)
        val doc = document(a, b)
        val moved = a.translated(5f, 5f)

        doc.replaceItems(1L, listOf(a), listOf(moved))
        assertSame(moved, doc.page(1L)!!.items[0])

        doc.undo()
        assertSame(a, doc.page(1L)!!.items[0])
    }

    @Test
    fun `un cambio nuevo borra lo que se podia rehacer`() {
        val doc = document()
        doc.addItems(1L, listOf(stroke(1)))
        doc.undo()

        doc.addItems(1L, listOf(stroke(2)))

        assertFalse(doc.canRedo)
    }

    @Test
    fun `eliminar una pagina descarta su historial`() {
        val doc = InkDocument(
            listOf(
                InkPage(1L, null, PageTemplate.BLANK, 612f, 792f, emptyList()),
                InkPage(2L, null, PageTemplate.BLANK, 612f, 792f, emptyList()),
            ),
        )
        doc.addItems(2L, listOf(stroke(1)))

        doc.removePage(2L)

        assertFalse(doc.canUndo)
        assertEquals(1, doc.pages.size)
    }

    @Test
    fun `los oyentes reciben la pagina que cambio y la version aumenta`() {
        val doc = document()
        val changed = mutableListOf<Set<Long>>()
        doc.addListener { changed += it }
        val before = doc.page(1L)!!.version

        doc.addItems(1L, listOf(stroke(1)))

        assertEquals(listOf(setOf(1L)), changed)
        assertTrue(doc.page(1L)!!.version > before)
    }
}
