package com.fabrimena.inknotes.domain.ink

/** Elemento junto con la posición que ocupaba en la página, para poder restaurarlo en su lugar. */
data class IndexedItem(val index: Int, val item: InkItem)

/** Una página abierta en el editor. Sus elementos solo cambian a través de [InkDocument]. */
class InkPage(
    val id: Long,
    /** Página del PDF que se dibuja de fondo, o `null` si es una página en blanco con plantilla. */
    val pdfPageIndex: Int?,
    template: PageTemplate,
    val width: Float,
    val height: Float,
    items: List<InkItem>,
) {
    internal val mutableItems = ArrayList(items)

    /** Elementos en orden de dibujo. */
    val items: List<InkItem> get() = mutableItems

    var template: PageTemplate = template
        internal set

    /** Aumenta con cada cambio; los cachés de dibujo lo comparan para saber si están vigentes. */
    var version: Int = 0
        internal set
}

/** Un cambio que se puede deshacer y rehacer. */
sealed class InkEdit {
    /** Páginas que toca el cambio. */
    abstract val pageIds: Set<Long>

    class AddItems(val pageId: Long, val items: List<InkItem>) : InkEdit() {
        override val pageIds: Set<Long> get() = setOf(pageId)
    }

    class RemoveItems(val pageId: Long, val removed: List<IndexedItem>) : InkEdit() {
        override val pageIds: Set<Long> get() = setOf(pageId)
    }

    /** Reemplaza cada elemento de [before] por el de [after] en la misma posición (mover, escalar). */
    class ReplaceItems(val pageId: Long, val before: List<InkItem>, val after: List<InkItem>) : InkEdit() {
        override val pageIds: Set<Long> get() = setOf(pageId)
    }

    /** Varios cambios que se deshacen juntos, por ejemplo todo lo que borró un solo gesto del borrador. */
    class Composite(val edits: List<InkEdit>) : InkEdit() {
        override val pageIds: Set<Long> get() = edits.flatMapTo(HashSet()) { it.pageIds }
    }
}

/**
 * Tinta de un documento abierto, con historial para deshacer y rehacer.
 *
 * Se usa solo desde el hilo principal. Los cambios avisan a los oyentes con el id de la página, para que
 * la vista vuelva a grabar solo esa página y el guardado escriba solo los archivos que cambiaron.
 */
class InkDocument(pages: List<InkPage>) {

    fun interface Listener {
        fun onPagesChanged(pageIds: Set<Long>)
    }

    private val mutablePages = ArrayList(pages)
    val pages: List<InkPage> get() = mutablePages

    private val undoStack = ArrayDeque<InkEdit>()
    private val redoStack = ArrayDeque<InkEdit>()
    private val listeners = ArrayList<Listener>()
    private val historyListeners = ArrayList<() -> Unit>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun addListener(listener: Listener) {
        listeners += listener
    }

    fun removeListener(listener: Listener) {
        listeners -= listener
    }

    fun addHistoryListener(listener: () -> Unit) {
        historyListeners += listener
    }

    fun page(id: Long): InkPage? = mutablePages.firstOrNull { it.id == id }

    fun indexOfPage(id: Long): Int = mutablePages.indexOfFirst { it.id == id }

    // --- Cambios con historial -------------------------------------------------------------------

    fun addItems(pageId: Long, items: List<InkItem>) {
        if (items.isEmpty()) return
        val edit = InkEdit.AddItems(pageId, items)
        apply(edit)
        record(edit)
        notifyPages(edit.pageIds)
    }

    fun removeItems(pageId: Long, items: List<InkItem>) {
        val removed = removeWithoutHistory(pageId, items)
        if (removed.isEmpty()) return
        record(InkEdit.RemoveItems(pageId, removed))
    }

    fun replaceItems(pageId: Long, before: List<InkItem>, after: List<InkItem>) {
        require(before.size == after.size)
        if (before.isEmpty()) return
        val edit = InkEdit.ReplaceItems(pageId, before, after)
        apply(edit)
        record(edit)
        notifyPages(edit.pageIds)
    }

    /**
     * Quita elementos sin registrarlos en el historial y devuelve qué se quitó. El borrador lo usa en
     * cada movimiento y al final registra un solo cambio con [record].
     */
    fun removeWithoutHistory(pageId: Long, items: List<InkItem>): List<IndexedItem> {
        val page = page(pageId) ?: return emptyList()
        val removed = items.mapNotNull { item ->
            val index = page.mutableItems.indexOfFirstIdentity(item)
            if (index >= 0) IndexedItem(index, item) else null
        }.sortedBy { it.index }
        if (removed.isEmpty()) return removed
        for (k in removed.indices.reversed()) page.mutableItems.removeAt(removed[k].index)
        page.version++
        notifyPages(setOf(pageId))
        return removed
    }

    /** Registra un cambio ya aplicado. */
    fun record(edit: InkEdit) {
        undoStack.addLast(edit)
        if (undoStack.size > MAX_HISTORY) undoStack.removeFirstOrNull()
        redoStack.clear()
        notifyHistory()
    }

    fun undo(): Set<Long> {
        val edit = undoStack.removeLastOrNull() ?: return emptySet()
        revert(edit)
        redoStack.addLast(edit)
        notifyPages(edit.pageIds)
        notifyHistory()
        return edit.pageIds
    }

    fun redo(): Set<Long> {
        val edit = redoStack.removeLastOrNull() ?: return emptySet()
        apply(edit)
        undoStack.addLast(edit)
        notifyPages(edit.pageIds)
        notifyHistory()
        return edit.pageIds
    }

    // --- Páginas (sin historial) -----------------------------------------------------------------

    fun insertPage(index: Int, page: InkPage) {
        mutablePages.add(index.coerceIn(0, mutablePages.size), page)
        notifyPages(emptySet())
    }

    fun removePage(pageId: Long) {
        if (!mutablePages.removeAll { it.id == pageId }) return
        // Los cambios de esa página ya no se pueden deshacer.
        undoStack.removeAll { pageId in it.pageIds }
        redoStack.removeAll { pageId in it.pageIds }
        notifyPages(emptySet())
        notifyHistory()
    }

    fun setTemplate(pageId: Long, template: PageTemplate) {
        val page = page(pageId) ?: return
        page.template = template
        page.version++
        notifyPages(setOf(pageId))
    }

    // --- Aplicar y revertir ----------------------------------------------------------------------

    private fun apply(edit: InkEdit) {
        when (edit) {
            is InkEdit.AddItems -> page(edit.pageId)?.let { page ->
                page.mutableItems.addAll(edit.items)
                page.version++
            }

            is InkEdit.RemoveItems -> page(edit.pageId)?.let { page ->
                for (entry in edit.removed.reversed()) {
                    val index = page.mutableItems.indexOfFirstIdentity(entry.item)
                    if (index >= 0) page.mutableItems.removeAt(index)
                }
                page.version++
            }

            is InkEdit.ReplaceItems -> page(edit.pageId)?.let { page ->
                swap(page, edit.before, edit.after)
            }

            is InkEdit.Composite -> edit.edits.forEach(::apply)
        }
    }

    private fun revert(edit: InkEdit) {
        when (edit) {
            is InkEdit.AddItems -> page(edit.pageId)?.let { page ->
                for (item in edit.items) {
                    val index = page.mutableItems.indexOfFirstIdentity(item)
                    if (index >= 0) page.mutableItems.removeAt(index)
                }
                page.version++
            }

            is InkEdit.RemoveItems -> page(edit.pageId)?.let { page ->
                for (entry in edit.removed) {
                    page.mutableItems.add(entry.index.coerceIn(0, page.mutableItems.size), entry.item)
                }
                page.version++
            }

            is InkEdit.ReplaceItems -> page(edit.pageId)?.let { page ->
                swap(page, edit.after, edit.before)
            }

            is InkEdit.Composite -> edit.edits.asReversed().forEach(::revert)
        }
    }

    private fun swap(page: InkPage, from: List<InkItem>, to: List<InkItem>) {
        for (i in from.indices) {
            val index = page.mutableItems.indexOfFirstIdentity(from[i])
            if (index >= 0) page.mutableItems[index] = to[i]
        }
        page.version++
    }

    private fun notifyPages(pageIds: Set<Long>) {
        for (listener in listeners.toList()) listener.onPagesChanged(pageIds)
    }

    private fun notifyHistory() {
        for (listener in historyListeners.toList()) listener()
    }

    private companion object {
        const val MAX_HISTORY = 200

        fun List<InkItem>.indexOfFirstIdentity(item: InkItem): Int {
            for (i in indices) if (this[i] === item) return i
            return -1
        }
    }
}
