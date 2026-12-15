package com.fabrimena.inknotes.ui.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderNode
import android.os.Build
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import com.fabrimena.inknotes.data.files.PdfSource
import com.fabrimena.inknotes.domain.ink.Bounds
import com.fabrimena.inknotes.domain.ink.HitTest
import com.fabrimena.inknotes.domain.ink.InkDocument
import com.fabrimena.inknotes.domain.ink.InkEdit
import com.fabrimena.inknotes.domain.ink.InkIds
import com.fabrimena.inknotes.domain.ink.InkItem
import com.fabrimena.inknotes.domain.ink.InkPage
import com.fabrimena.inknotes.domain.ink.InkTool
import com.fabrimena.inknotes.domain.ink.Shape
import com.fabrimena.inknotes.domain.ink.ShapeGeometry
import com.fabrimena.inknotes.domain.ink.ShapeKind
import com.fabrimena.inknotes.domain.ink.Stroke
import com.fabrimena.inknotes.domain.ink.StrokeGeometry
import com.fabrimena.inknotes.domain.ink.StrokePredictor
import com.fabrimena.inknotes.domain.ink.unionBounds
import com.fabrimena.inknotes.ink.AndroidPathSink
import com.fabrimena.inknotes.ink.InkPaints
import com.fabrimena.inknotes.ink.InkRenderer
import com.fabrimena.inknotes.ink.ItemGeometry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lienzo del editor: muestra las páginas una debajo de otra y recibe el lápiz.
 *
 * Es una `View` propia y no un composable porque así controla cada detalle del camino del lápiz:
 *
 * 1. **Eventos sin búfer**: al tocar con el lápiz se pide `requestUnbufferedDispatch`, así Android entrega
 *    cada muestra del lápiz apenas llega en lugar de agruparlas una vez por cuadro.
 * 2. **Todas las muestras**: se leen también los puntos históricos de cada evento.
 * 3. **Predicción**: se dibuja un tramo corto extrapolado para compensar la latencia de la pantalla.
 * 4. **Trazo en tramos**: el trazo en curso se congela en tramos de [CHUNK] puntos; en cada cuadro solo se
 *    reconstruye el último tramo, así un trazo largo cuesta lo mismo que uno corto.
 * 5. **RenderNode por página**: la tinta terminada se graba una vez en una lista de dibujo de la GPU.
 *    Desplazarse o hacer zoom solo la reproduce, sin recorrer los trazos, y se ve nítida a cualquier zoom.
 *
 * El dedo desplaza y hace zoom (con dos dedos); tocar con dos dedos deshace y con tres rehace. Mientras el
 * lápiz está en la pantalla se ignoran los dedos, para que la palma no raye ni mueva la página.
 */
@SuppressLint("ViewConstructor")
class InkCanvasView(context: Context) : View(context) {

    interface Listener {
        fun onCurrentPageChanged(index: Int)
        fun onSelectionChanged(hasSelection: Boolean)
        fun onUndoGesture()
        fun onRedoGesture()
    }

    var listener: Listener? = null

    var config: CanvasConfig = CanvasConfig()
        set(value) {
            val toolChanged = field.tool != value.tool
            field = value
            if (toolChanged) {
                cancelPenGesture()
                if (value.tool != EditorTool.SELECT && value.tool != EditorTool.SHAPE) clearSelection()
            }
        }

    private val density = resources.displayMetrics.density
    private val viewConfig = ViewConfiguration.get(context)
    private val touchSlop = viewConfig.scaledTouchSlop.toFloat()
    private val minFlingVelocity = viewConfig.scaledMinimumFlingVelocity.toFloat()
    private val maxFlingVelocity = viewConfig.scaledMaximumFlingVelocity.toFloat()
    private val pad = PAGE_PADDING_DP * density

    // --- Documento -------------------------------------------------------------------------------

    private var document: InkDocument? = null
    private var pdfSource: PdfSource? = null
    private var pdfTiles: PdfTileCache? = null
    private var scope: CoroutineScope? = null
    private val documentListener = InkDocument.Listener { pageIds -> onDocumentChanged(pageIds) }

    // --- Disposición (unidades de página) y vista (píxeles) --------------------------------------

    private var pageTops = FloatArray(0)
    private var maxPageWidth = DEFAULT_PAGE_WIDTH
    private var totalHeight = 0f

    private var viewW = 0f
    private var viewH = 0f
    private var scale = 1f
    private var fitScale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var hasLayout = false
    private var pendingViewport: ViewportState? = null
    private var currentPage = -1

    // --- Dibujo ----------------------------------------------------------------------------------

    private val paints = InkPaints()
    private val pageCaches = HashMap<Long, PageCache>()
    private val pageRect = RectF()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val lassoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = ACCENT
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 5f * density), 0f)
    }
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = ACCENT
        pathEffect = DashPathEffect(floatArrayOf(8f * density, 5f * density), 0f)
    }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT }
    private val handleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = Color.WHITE
    }
    private val eraserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0xFF8A8A92.toInt()
    }
    private val messagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8A8A92.toInt()
        textAlign = Paint.Align.CENTER
        textSize = 14f
    }

    // --- Gestos ----------------------------------------------------------------------------------

    private var penGesture: PenGesture? = null
    private var selection: Selection? = null

    private var fingerActive = false
    private var fingerStartTime = 0L
    private var maxFingers = 0
    private var fingerTravel = 0f
    private var fingerZoom = 0f
    private var lastFocusX = 0f
    private var lastFocusY = 0f
    private var lastSpan = 0f
    private var velocityTracker: VelocityTracker? = null
    private val scroller = OverScroller(context)
    private val predictionOut = FloatArray(2)

    private val tileRunnable = Runnable { updatePdfTiles() }

    // =============================================================================================
    // API pública
    // =============================================================================================

    /** Conecta el documento (o lo suelta con `null`). */
    fun bind(document: InkDocument?, pdf: PdfSource?) {
        if (this.document === document && pdfSource === pdf) return
        this.document?.removeListener(documentListener)
        cancelPenGesture()
        selection = null
        pageCaches.values.forEach { it.node.discardDisplayList() }
        pageCaches.clear()
        pdfTiles?.clear()
        pdfTiles = null

        this.document = document
        pdfSource = pdf
        document?.addListener(documentListener)
        createPdfTilesIfNeeded()
        currentPage = -1
        relayout()
        invalidate()
    }

    fun restoreViewport(state: ViewportState?) {
        if (state == null) return
        if (hasLayout) {
            applyViewport(state)
            onViewportChanged()
        } else {
            pendingViewport = state
        }
    }

    fun viewportState(): ViewportState? {
        if (!hasLayout) return pendingViewport
        return ViewportState(zoom = scale / fitScale, docX = toDocX(0f), docY = toDocY(0f))
    }

    fun scrollToPage(index: Int) {
        if (index !in pageTops.indices) return
        flingStop()
        offsetY = pad + pageTops[index] * scale - pad
        clampOffsets()
        onViewportChanged()
    }

    fun deleteSelection() {
        val current = selection ?: return
        clearSelection()
        document?.removeItems(current.pageId, current.items)
    }

    fun duplicateSelection() {
        val current = selection ?: return
        val offset = DUPLICATE_OFFSET
        val copies = current.items.map { it.withId(InkIds.next()).translated(offset, offset) }
        document?.addItems(current.pageId, copies)
        setSelection(Selection(current.pageId, copies))
    }

    fun clearSelection() {
        if (selection == null) return
        selection = null
        listener?.onSelectionChanged(false)
        invalidate()
    }

    // =============================================================================================
    // Ciclo de vida
    // =============================================================================================

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (scope == null) scope = MainScope()
        createPdfTilesIfNeeded()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tileRunnable)
        pdfTiles?.clear()
        pdfTiles = null
        scope?.cancel()
        scope = null
        velocityTracker?.recycle()
        velocityTracker = null
        super.onDetachedFromWindow()
    }

    private fun createPdfTilesIfNeeded() {
        val pdf = pdfSource ?: return
        val currentScope = scope ?: return
        if (pdfTiles == null) pdfTiles = PdfTileCache(pdf, currentScope) { invalidate() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w == 0 || h == 0) return
        val previous = if (hasLayout) viewportState() else null
        viewW = w.toFloat()
        viewH = h.toFloat()
        updateFitScale()
        val target = pendingViewport ?: previous
        pendingViewport = null
        if (target != null) {
            applyViewport(target)
        } else {
            scale = fitScale
            offsetX = 0f
            offsetY = 0f
        }
        hasLayout = true
        clampOffsets()
        onViewportChanged()
    }

    // =============================================================================================
    // Disposición y transformaciones
    // =============================================================================================

    private fun relayout() {
        val pages = document?.pages.orEmpty()
        pageTops = FloatArray(pages.size)
        var y = 0f
        var widest = 0f
        for (i in pages.indices) {
            pageTops[i] = y
            y += pages[i].height + PAGE_GAP
            widest = max(widest, pages[i].width)
        }
        totalHeight = if (pages.isEmpty()) 0f else y - PAGE_GAP
        maxPageWidth = if (widest > 0f) widest else DEFAULT_PAGE_WIDTH
        if (viewW > 0f) {
            val zoom = if (hasLayout) scale / fitScale else 1f
            updateFitScale()
            scale = (fitScale * zoom).coerceIn(minScale(), maxScale())
            clampOffsets()
            onViewportChanged()
        }
    }

    private fun updateFitScale() {
        fitScale = max(0.05f, (viewW - 2 * pad) / maxPageWidth)
    }

    private fun applyViewport(state: ViewportState) {
        scale = (fitScale * state.zoom).coerceIn(minScale(), maxScale())
        offsetX = pad + state.docX * scale + centerX()
        offsetY = pad + state.docY * scale
        clampOffsets()
    }

    private fun minScale() = fitScale * MIN_ZOOM
    private fun maxScale() = fitScale * MAX_ZOOM

    private fun contentWidth() = maxPageWidth * scale + 2 * pad
    private fun contentHeight() = totalHeight * scale + 2 * pad
    private fun centerX() = max(0f, (viewW - contentWidth()) / 2f)

    private fun toScreenX(docX: Float) = pad + docX * scale - offsetX + centerX()
    private fun toScreenY(docY: Float) = pad + docY * scale - offsetY
    private fun toDocX(screenX: Float) = (screenX - pad + offsetX - centerX()) / scale
    private fun toDocY(screenY: Float) = (screenY - pad + offsetY) / scale

    private fun pageLeft(page: InkPage) = (maxPageWidth - page.width) / 2f

    private fun clampOffsets() {
        offsetX = offsetX.coerceIn(0f, max(0f, contentWidth() - viewW))
        offsetY = offsetY.coerceIn(0f, max(0f, contentHeight() - viewH))
    }

    /** Índice de la página que contiene el punto del documento, o -1. [tolerance] amplía cada página. */
    private fun pageIndexAt(docX: Float, docY: Float, tolerance: Float = 0f): Int {
        val pages = document?.pages ?: return -1
        val index = lastPageStartingAbove(docY + tolerance)
        if (index < 0) return -1
        val page = pages[index]
        val left = pageLeft(page)
        val top = pageTops[index]
        val inside = docY <= top + page.height + tolerance &&
            docX >= left - tolerance && docX <= left + page.width + tolerance
        return if (inside) index else -1
    }

    /** Última página cuyo borde superior está en [docY] o antes (búsqueda binaria). */
    private fun lastPageStartingAbove(docY: Float): Int {
        var lo = 0
        var hi = pageTops.size - 1
        var result = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (pageTops[mid] <= docY) {
                result = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return result
    }

    private fun onViewportChanged() {
        invalidate()
        if (pdfTiles != null) {
            removeCallbacks(tileRunnable)
            postDelayed(tileRunnable, TILE_DELAY_MS)
        }
        updateCurrentPage()
    }

    private fun updateCurrentPage() {
        if (pageTops.isEmpty() || !hasLayout) return
        val index = lastPageStartingAbove(toDocY(viewH / 2f)).coerceAtLeast(0)
        if (index != currentPage) {
            currentPage = index
            listener?.onCurrentPageChanged(index)
        }
    }

    private fun onDocumentChanged(pageIds: Set<Long>) {
        val doc = document ?: return
        if (pageIds.isEmpty()) {
            // Cambió la lista de páginas.
            val alive = doc.pages.mapTo(HashSet()) { it.id }
            val iterator = pageCaches.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key !in alive) {
                    entry.value.node.discardDisplayList()
                    iterator.remove()
                }
            }
            relayout()
        }
        // Si un cambio (deshacer, borrador) quitó elementos seleccionados, la selección ya no vale.
        selection?.let { current ->
            val page = doc.page(current.pageId)
            if (page == null || current.items.any { item -> page.items.none { it === item } }) clearSelection()
        }
        invalidate()
    }

    // =============================================================================================
    // Dibujo
    // =============================================================================================

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(DESK)
        val doc = document ?: return
        val pages = doc.pages
        if (pages.isEmpty() || !hasLayout) return

        val hardware = canvas.isHardwareAccelerated
        val docBottom = toDocY(viewH)
        val first = max(0, lastPageStartingAbove(toDocY(0f)))
        var index = first
        while (index < pages.size && pageTops[index] <= docBottom) {
            drawPage(canvas, pages[index], index, hardware)
            index++
        }
        val last = index - 1

        selection?.let { drawSelectionFrame(canvas, it) }
        penGesture?.drawOverlay(canvas)

        prefetchPdf(pages, first - 1, last + 1)
        trimCaches(pages, first, last)
    }

    private fun drawPage(canvas: Canvas, page: InkPage, index: Int, hardware: Boolean) {
        val left = toScreenX(pageLeft(page))
        val top = toScreenY(pageTops[index])
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        canvas.clipRect(0f, 0f, page.width, page.height)
        canvas.drawColor(Color.WHITE)

        page.pdfPageIndex?.let { drawPdf(canvas, it, page) }

        val cache = pageCaches.getOrPut(page.id) { PageCache() }
        val currentSelection = selection?.takeIf { it.pageId == page.id }
        ensureRecorded(page, cache, currentSelection?.items, hardware)
        if (hardware) {
            canvas.drawRenderNode(cache.node)
        } else {
            InkRenderer.drawTemplate(canvas, page.template, page.width, page.height, paints)
            InkRenderer.drawItems(canvas, page.items, paints, cache::geometryOf, currentSelection?.items?.toHashSet())
        }

        currentSelection?.let { drawSelectedItems(canvas, it, cache) }
        (penGesture as? DrawGesture)?.takeIf { it.page === page }?.stroke?.draw(canvas)
        (penGesture as? ShapeGesture)?.takeIf { it.page === page }?.drawPreview(canvas)
        canvas.restore()
    }

    private fun drawPdf(canvas: Canvas, pdfIndex: Int, page: InkPage) {
        val tiles = pdfTiles
        if (tiles == null) {
            if (pdfSource == null) {
                canvas.drawText(MISSING_PDF, page.width / 2f, page.height / 2f, messagePaint)
            }
            return
        }
        val base = tiles.base(pdfIndex, page.width, page.height, (page.width * fitScale).roundToInt())
        if (base != null) {
            pageRect.set(0f, 0f, page.width, page.height)
            canvas.drawBitmap(base, null, pageRect, bitmapPaint)
        }
        tiles.tile(pdfIndex)?.let { canvas.drawBitmap(it.bitmap, null, it.rect, bitmapPaint) }
    }

    /** Graba la lista de dibujo de la página si cambió su tinta o la selección que se excluye. */
    private fun ensureRecorded(page: InkPage, cache: PageCache, excluded: List<InkItem>?, hardware: Boolean) {
        if (cache.version == page.version && cache.excluded === excluded) return
        val fresh = HashMap<InkItem, ItemGeometry>(page.items.size * 2)
        for (item in page.items) fresh[item] = cache.geometry[item] ?: InkRenderer.geometry(item)
        cache.geometry = fresh
        cache.version = page.version
        cache.excluded = excluded
        if (!hardware) return
        val node = cache.node
        node.setPosition(0, 0, ceil(page.width).toInt(), ceil(page.height).toInt())
        val recording = node.beginRecording()
        try {
            if (page.pdfPageIndex == null) {
                InkRenderer.drawTemplate(recording, page.template, page.width, page.height, paints)
            }
            InkRenderer.drawItems(recording, page.items, paints, cache::geometryOf, excluded?.toHashSet())
        } finally {
            node.endRecording()
        }
    }

    private fun drawSelectedItems(canvas: Canvas, current: Selection, cache: PageCache) {
        canvas.save()
        val b = current.bounds
        canvas.translate(current.dx + b.left, current.dy + b.top)
        canvas.scale(current.scale, current.scale)
        canvas.translate(-b.left, -b.top)
        InkRenderer.drawItems(canvas, current.items, paints, cache::geometryOf)
        canvas.restore()
    }

    private fun drawSelectionFrame(canvas: Canvas, current: Selection) {
        val rect = selectionScreenRect(current) ?: return
        canvas.drawRect(rect, selectionPaint)
        val radius = HANDLE_RADIUS_DP * density
        canvas.drawCircle(rect.right, rect.bottom, radius, handleFill)
        canvas.drawCircle(rect.right, rect.bottom, radius, handleStroke)
    }

    /** Rectángulo de la selección en pantalla, con la transformación en curso. */
    private fun selectionScreenRect(current: Selection): RectF? {
        val doc = document ?: return null
        val index = doc.indexOfPage(current.pageId)
        if (index < 0) return null
        val page = doc.pages[index]
        val originX = pageLeft(page)
        val originY = pageTops[index]
        val b = current.bounds
        val margin = SELECTION_MARGIN_DP * density
        return RectF(
            toScreenX(originX + b.left + current.dx) - margin,
            toScreenY(originY + b.top + current.dy) - margin,
            toScreenX(originX + b.left + b.width * current.scale + current.dx) + margin,
            toScreenY(originY + b.top + b.height * current.scale + current.dy) + margin,
        )
    }

    private fun prefetchPdf(pages: List<InkPage>, from: Int, to: Int) {
        val tiles = pdfTiles ?: return
        for (i in from..to) {
            val page = pages.getOrNull(i) ?: continue
            val pdfIndex = page.pdfPageIndex ?: continue
            tiles.prefetch(pdfIndex, page.width, page.height, (page.width * fitScale).roundToInt())
        }
    }

    /** Suelta las listas de dibujo de las páginas lejanas para no acumular memoria en documentos largos. */
    private fun trimCaches(pages: List<InkPage>, first: Int, last: Int) {
        if (pageCaches.size <= MAX_CACHED_PAGES) return
        val keep = HashSet<Long>()
        for (i in max(0, first - CACHE_MARGIN)..min(pages.size - 1, last + CACHE_MARGIN)) keep += pages[i].id
        val iterator = pageCaches.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in keep) {
                entry.value.node.discardDisplayList()
                iterator.remove()
            }
        }
    }

    /** Pide los mosaicos de detalle del PDF cuando la vista se queda quieta. */
    private fun updatePdfTiles() {
        val tiles = pdfTiles ?: return
        val doc = document ?: return
        if (fingerActive || !scroller.isFinished) {
            postDelayed(tileRunnable, TILE_DELAY_MS)
            return
        }
        if (scale <= fitScale * DETAIL_THRESHOLD) {
            tiles.clearTiles()
            return
        }
        val visible = HashSet<Int>()
        val docTop = toDocY(0f)
        val docBottom = toDocY(viewH)
        var index = max(0, lastPageStartingAbove(docTop))
        while (index < doc.pages.size && pageTops[index] <= docBottom) {
            val page = doc.pages[index]
            val pdfIndex = page.pdfPageIndex
            if (pdfIndex != null) {
                val left = pageLeft(page)
                val top = pageTops[index]
                val region = RectF(
                    max(0f, toDocX(0f) - left),
                    max(0f, docTop - top),
                    min(page.width, toDocX(viewW) - left),
                    min(page.height, docBottom - top),
                )
                if (region.width() > 0f && region.height() > 0f) {
                    visible += pdfIndex
                    tiles.requestTile(pdfIndex, page.width, page.height, region, scale)
                }
            }
            index++
        }
        tiles.retainTiles(visible)
    }

    // =============================================================================================
    // Entrada
    // =============================================================================================

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> onPointerDown(event)
            MotionEvent.ACTION_MOVE -> {
                penGesture?.let { onPenMove(event, it) }
                if (fingerActive) fingerMove(event)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> onPointerUp(event)
            MotionEvent.ACTION_CANCEL -> {
                cancelPenGesture()
                endFingerGesture()
            }
        }
        return true
    }

    private fun onPointerDown(event: MotionEvent) {
        val index = event.actionIndex
        val toolType = event.getToolType(index)
        val penLike = toolType == MotionEvent.TOOL_TYPE_STYLUS ||
            toolType == MotionEvent.TOOL_TYPE_ERASER ||
            toolType == MotionEvent.TOOL_TYPE_MOUSE

        if (penLike) {
            val active = penGesture
            if (active != null) {
                // Si se estaba dibujando con el dedo, era la palma: el lápiz tiene prioridad.
                if (!active.isFinger) return
                cancelPenGesture()
            }
            endFingerGesture()
            val eraser = toolType == MotionEvent.TOOL_TYPE_ERASER ||
                (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
            startPenGesture(event, index, isFinger = false, forceEraser = eraser)
            // Entrega inmediata de cada muestra del lápiz, sin esperar al siguiente cuadro.
            requestUnbufferedDispatch(event)
            return
        }

        val gesture = penGesture
        when {
            gesture != null -> {
                // Un segundo dedo justo después de empezar a dibujar con el dedo es un gesto de zoom.
                val young = event.eventTime - gesture.startTime < FINGER_CONVERT_MS || gesture.samples < FINGER_CONVERT_SAMPLES
                if (gesture.isFinger && young) {
                    gesture.cancel()
                    penGesture = null
                    invalidate()
                    fingerDown(event)
                }
                // Si no, es la palma mientras se escribe: se ignora.
            }

            config.fingerDrawing && !fingerActive && event.actionMasked == MotionEvent.ACTION_DOWN -> {
                // Fuera de las páginas el dedo sigue desplazando aunque dibujar con el dedo esté activo.
                if (!startPenGesture(event, index, isFinger = true, forceEraser = false)) fingerDown(event)
            }

            else -> fingerDown(event)
        }
    }

    private fun onPointerUp(event: MotionEvent) {
        val index = event.actionIndex
        val id = event.getPointerId(index)
        val gesture = penGesture
        if (gesture != null && gesture.pointerId == id) {
            val canceled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                (event.flags and MotionEvent.FLAG_CANCELED) != 0
            if (canceled) {
                cancelPenGesture()
            } else {
                gesture.move(event.getX(index), event.getY(index), pressureOf(event, index, gesture.isFinger), event.eventTime)
                gesture.finish()
                penGesture = null
                invalidate()
            }
            return
        }
        if (fingerActive) fingerUp(event)
    }

    /** Empieza el gesto de la herramienta activa. Devuelve falso si no aplica (por ejemplo, fuera de las páginas). */
    private fun startPenGesture(event: MotionEvent, index: Int, isFinger: Boolean, forceEraser: Boolean): Boolean {
        flingStop()
        val x = event.getX(index)
        val y = event.getY(index)
        val id = event.getPointerId(index)
        val time = event.eventTime
        val tool = if (forceEraser) EditorTool.ERASER else config.tool
        val pageIndex = pageIndexAt(toDocX(x), toDocY(y))

        val gesture: PenGesture? = when (tool) {
            EditorTool.PEN, EditorTool.HIGHLIGHTER -> if (pageIndex >= 0) {
                val inkTool = if (tool == EditorTool.PEN) InkTool.PEN else InkTool.HIGHLIGHTER
                DrawGesture(id, isFinger, time, pageIndex, inkTool)
            } else {
                null
            }

            EditorTool.ERASER -> EraseGesture(id, isFinger, time)

            EditorTool.SELECT -> selectionGestureAt(id, isFinger, time, x, y) ?: run {
                clearSelection()
                if (pageIndex >= 0) LassoGesture(id, isFinger, time, pageIndex) else null
            }

            EditorTool.SHAPE -> selectionGestureAt(id, isFinger, time, x, y) ?: run {
                clearSelection()
                if (pageIndex >= 0) ShapeGesture(id, isFinger, time, pageIndex) else null
            }
        }
        if (gesture == null) return false
        penGesture = gesture
        gesture.move(x, y, pressureOf(event, index, isFinger), time)
        gesture.afterMove()
        invalidate()
        return true
    }

    private fun onPenMove(event: MotionEvent, gesture: PenGesture) {
        val index = event.findPointerIndex(gesture.pointerId)
        if (index < 0) return
        for (h in 0 until event.historySize) {
            val pressure = if (gesture.isFinger || !config.pressureEnabled) 1f else sanitize(event.getHistoricalPressure(index, h))
            gesture.move(event.getHistoricalX(index, h), event.getHistoricalY(index, h), pressure, event.getHistoricalEventTime(h))
        }
        gesture.move(event.getX(index), event.getY(index), pressureOf(event, index, gesture.isFinger), event.eventTime)
        gesture.afterMove()
        invalidate()
    }

    private fun pressureOf(event: MotionEvent, index: Int, isFinger: Boolean): Float =
        if (isFinger || !config.pressureEnabled) 1f else sanitize(event.getPressure(index))

    private fun sanitize(pressure: Float): Float = if (pressure.isNaN()) 1f else pressure.coerceIn(0f, 1f)

    private fun cancelPenGesture() {
        penGesture?.cancel()
        penGesture = null
        invalidate()
    }

    // --- Dedos: desplazar, zoom y toques de deshacer/rehacer -------------------------------------

    private fun isFinger(event: MotionEvent, index: Int): Boolean {
        val type = event.getToolType(index)
        return type == MotionEvent.TOOL_TYPE_FINGER || type == MotionEvent.TOOL_TYPE_UNKNOWN
    }

    private fun fingerDown(event: MotionEvent) {
        if (!fingerActive) {
            fingerActive = true
            fingerStartTime = event.eventTime
            maxFingers = 0
            fingerTravel = 0f
            fingerZoom = 0f
            flingStop()
            velocityTracker?.recycle()
            velocityTracker = VelocityTracker.obtain()
        }
        velocityTracker?.addMovement(event)
        resetFingerReference(event, -1)
        var count = 0
        for (i in 0 until event.pointerCount) if (isFinger(event, i)) count++
        maxFingers = max(maxFingers, count)
    }

    /** Toma como referencia el centro y la separación de los dedos, para que no salte al sumar o quitar uno. */
    private fun resetFingerReference(event: MotionEvent, skipIndex: Int) {
        var sumX = 0f
        var sumY = 0f
        var count = 0
        for (i in 0 until event.pointerCount) {
            if (i == skipIndex || !isFinger(event, i)) continue
            sumX += event.getX(i)
            sumY += event.getY(i)
            count++
        }
        if (count == 0) return
        lastFocusX = sumX / count
        lastFocusY = sumY / count
        lastSpan = spanOf(event, skipIndex, lastFocusX, lastFocusY)
    }

    private fun spanOf(event: MotionEvent, skipIndex: Int, focusX: Float, focusY: Float): Float {
        var total = 0f
        var count = 0
        for (i in 0 until event.pointerCount) {
            if (i == skipIndex || !isFinger(event, i)) continue
            total += hypot(event.getX(i) - focusX, event.getY(i) - focusY)
            count++
        }
        return if (count >= 2) total / count else 0f
    }

    private fun fingerMove(event: MotionEvent) {
        velocityTracker?.addMovement(event)
        var sumX = 0f
        var sumY = 0f
        var count = 0
        for (i in 0 until event.pointerCount) {
            if (!isFinger(event, i)) continue
            sumX += event.getX(i)
            sumY += event.getY(i)
            count++
        }
        if (count == 0) return
        val focusX = sumX / count
        val focusY = sumY / count
        val span = spanOf(event, -1, focusX, focusY)
        val dx = focusX - lastFocusX
        val dy = focusY - lastFocusY
        fingerTravel += abs(dx) + abs(dy)

        if (count >= 2 && lastSpan > 0f && span > 0f) {
            val factor = span / lastSpan
            fingerZoom += abs(ln(factor))
            zoomBy(factor, focusX, focusY)
        }
        offsetX -= dx
        offsetY -= dy
        lastFocusX = focusX
        lastFocusY = focusY
        lastSpan = span
        clampOffsets()
        onViewportChanged()
    }

    private fun fingerUp(event: MotionEvent) {
        velocityTracker?.addMovement(event)
        var remaining = 0
        for (i in 0 until event.pointerCount) if (i != event.actionIndex && isFinger(event, i)) remaining++
        if (remaining > 0) {
            resetFingerReference(event, event.actionIndex)
            return
        }
        val duration = event.eventTime - fingerStartTime
        val tap = duration < MULTI_TAP_MS && fingerTravel < touchSlop * 2 && fingerZoom < 0.08f
        when {
            tap && maxFingers == 2 -> listener?.onUndoGesture()
            tap && maxFingers == 3 -> listener?.onRedoGesture()
            maxFingers == 1 -> fling(event.getPointerId(event.actionIndex))
        }
        endFingerGesture()
    }

    private fun endFingerGesture() {
        if (!fingerActive) return
        fingerActive = false
        velocityTracker?.recycle()
        velocityTracker = null
        onViewportChanged()
    }

    private fun zoomBy(factor: Float, focusX: Float, focusY: Float) {
        val docX = toDocX(focusX)
        val docY = toDocY(focusY)
        val newScale = (scale * factor).coerceIn(minScale(), maxScale())
        if (newScale == scale) return
        scale = newScale
        offsetX = pad + docX * scale + centerX() - focusX
        offsetY = pad + docY * scale - focusY
    }

    private fun fling(pointerId: Int) {
        val tracker = velocityTracker ?: return
        tracker.computeCurrentVelocity(1000, maxFlingVelocity)
        val vx = tracker.getXVelocity(pointerId)
        val vy = tracker.getYVelocity(pointerId)
        if (hypot(vx, vy) < minFlingVelocity) return
        scroller.fling(
            offsetX.roundToInt(), offsetY.roundToInt(),
            -vx.roundToInt(), -vy.roundToInt(),
            0, max(0f, contentWidth() - viewW).roundToInt(),
            0, max(0f, contentHeight() - viewH).roundToInt(),
        )
        postInvalidateOnAnimation()
    }

    private fun flingStop() {
        if (!scroller.isFinished) scroller.forceFinished(true)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            offsetX = scroller.currX.toFloat()
            offsetY = scroller.currY.toFloat()
            clampOffsets()
            onViewportChanged()
            postInvalidateOnAnimation()
        }
    }

    // --- Selección -------------------------------------------------------------------------------

    private fun setSelection(newSelection: Selection) {
        selection = newSelection
        listener?.onSelectionChanged(true)
        invalidate()
    }

    /** Si el toque cae sobre la selección (o su asa), devuelve el gesto para moverla o escalarla. */
    private fun selectionGestureAt(id: Int, isFinger: Boolean, time: Long, x: Float, y: Float): PenGesture? {
        val current = selection ?: return null
        val rect = selectionScreenRect(current) ?: return null
        val handleReach = HANDLE_TOUCH_DP * density
        return when {
            hypot(x - rect.right, y - rect.bottom) <= handleReach ->
                TransformGesture(id, isFinger, time, current, scaling = true, startX = x, startY = y)

            rect.left - touchSlop <= x && x <= rect.right + touchSlop && rect.top - touchSlop <= y && y <= rect.bottom + touchSlop ->
                TransformGesture(id, isFinger, time, current, scaling = false, startX = x, startY = y)

            else -> null
        }
    }

    private fun commitTransform(current: Selection) {
        if (current.dx == 0f && current.dy == 0f && current.scale == 1f) return
        val b = current.bounds
        val before = current.items
        val after = before.map { item ->
            var result: InkItem = item
            if (current.scale != 1f) result = result.scaled(current.scale, b.left, b.top)
            if (current.dx != 0f || current.dy != 0f) result = result.translated(current.dx, current.dy)
            result
        }
        // La selección se actualiza antes del cambio para que siga siendo válida cuando el documento avise.
        current.items = after
        current.resetTransform()
        document?.replaceItems(current.pageId, before, after)
        invalidate()
    }

    // =============================================================================================
    // Tipos internos
    // =============================================================================================

    private class PageCache {
        val node = RenderNode("page")
        var version = -1
        var excluded: List<InkItem>? = null
        var geometry = HashMap<InkItem, ItemGeometry>()

        fun geometryOf(item: InkItem): ItemGeometry = geometry.getOrPut(item) { InkRenderer.geometry(item) }
    }

    private class Selection(val pageId: Long, items: List<InkItem>) {
        var items: List<InkItem> = items
            set(value) {
                field = value
                bounds = value.unionBounds() ?: bounds
            }
        var bounds: Bounds = items.unionBounds() ?: Bounds(0f, 0f, 0f, 0f)
            private set
        var dx = 0f
        var dy = 0f
        var scale = 1f

        fun resetTransform() {
            dx = 0f
            dy = 0f
            scale = 1f
        }
    }

    /** Un gesto del lápiz (o del dedo, si dibujar con el dedo está activo). Recibe coordenadas de pantalla. */
    private abstract inner class PenGesture(val pointerId: Int, val isFinger: Boolean, val startTime: Long) {
        var samples = 0
            protected set

        abstract fun move(x: Float, y: Float, pressure: Float, time: Long)
        open fun afterMove() {}
        abstract fun finish()
        abstract fun cancel()
        open fun drawOverlay(canvas: Canvas) {}
    }

    /** Gesto que trabaja en las coordenadas de una sola página (la vista no se mueve mientras dura). */
    private abstract inner class PageGesture(pointerId: Int, isFinger: Boolean, startTime: Long, pageIndex: Int) :
        PenGesture(pointerId, isFinger, startTime) {
        val page: InkPage = document!!.pages[pageIndex]
        private val originX = toScreenX(pageLeft(page))
        private val originY = toScreenY(pageTops[pageIndex])
        protected val gestureScale = scale

        protected fun localX(screenX: Float) = (screenX - originX) / gestureScale
        protected fun localY(screenY: Float) = (screenY - originY) / gestureScale
    }

    private inner class DrawGesture(pointerId: Int, isFinger: Boolean, startTime: Long, pageIndex: Int, tool: InkTool) :
        PageGesture(pointerId, isFinger, startTime, pageIndex) {

        val stroke = LiveStroke(
            tool = tool,
            color = if (tool == InkTool.PEN) config.penColor else config.highlighterColor,
            baseWidth = if (tool == InkTool.PEN) config.penWidth else config.highlighterWidth,
        )
        private val predictor = StrokePredictor()
        private var lastX = Float.NaN
        private var lastY = Float.NaN

        override fun move(x: Float, y: Float, pressure: Float, time: Long) {
            if (!lastX.isNaN()) {
                val dx = x - lastX
                val dy = y - lastY
                if (dx * dx + dy * dy < MIN_SEGMENT_PX * MIN_SEGMENT_PX) return
            }
            lastX = x
            lastY = y
            val lx = localX(x)
            val ly = localY(y)
            stroke.add(lx, ly, pressure)
            predictor.add(lx, ly, time)
            samples++
        }

        override fun afterMove() {
            stroke.hasPrediction = predictor.predict(predictionOut, PREDICTION_MAX_DP * density / gestureScale)
            if (stroke.hasPrediction) {
                stroke.predictedX = predictionOut[0]
                stroke.predictedY = predictionOut[1]
            }
        }

        override fun finish() {
            stroke.hasPrediction = false
            if (stroke.count > 0) document?.addItems(page.id, listOf(stroke.toStroke()))
        }

        override fun cancel() = Unit
    }

    private inner class EraseGesture(pointerId: Int, isFinger: Boolean, startTime: Long) :
        PenGesture(pointerId, isFinger, startTime) {

        private val radiusPx = config.eraserRadiusPx
        private val batches = ArrayList<InkEdit.RemoveItems>()
        private var lastX = Float.NaN
        private var lastY = Float.NaN

        override fun move(x: Float, y: Float, pressure: Float, time: Long) {
            if (lastX.isNaN()) {
                eraseAt(x, y)
            } else {
                // Se muestrea el recorrido para no saltarse trazos finos con movimientos rápidos.
                val distance = hypot(x - lastX, y - lastY)
                val steps = ceil(distance / (radiusPx * 0.5f)).toInt().coerceIn(1, 64)
                for (k in 1..steps) {
                    val t = k.toFloat() / steps
                    eraseAt(lastX + (x - lastX) * t, lastY + (y - lastY) * t)
                }
            }
            lastX = x
            lastY = y
            samples++
        }

        private fun eraseAt(x: Float, y: Float) {
            val doc = document ?: return
            val radius = radiusPx / scale
            val docX = toDocX(x)
            val docY = toDocY(y)
            val index = pageIndexAt(docX, docY, radius)
            if (index < 0) return
            val page = doc.pages[index]
            val lx = docX - pageLeft(page)
            val ly = docY - pageTops[index]
            val hits = page.items.filter { HitTest.hitsCircle(it, lx, ly, radius) }
            if (hits.isEmpty()) return
            val removed = doc.removeWithoutHistory(page.id, hits)
            if (removed.isNotEmpty()) batches += InkEdit.RemoveItems(page.id, removed)
        }

        override fun finish() {
            if (batches.isEmpty()) return
            document?.record(if (batches.size == 1) batches[0] else InkEdit.Composite(batches.toList()))
            batches.clear()
        }

        // Lo borrado ya se aplicó; se registra igual para poder deshacerlo.
        override fun cancel() = finish()

        override fun drawOverlay(canvas: Canvas) {
            if (!lastX.isNaN()) canvas.drawCircle(lastX, lastY, radiusPx, eraserPaint)
        }
    }

    private inner class LassoGesture(pointerId: Int, isFinger: Boolean, startTime: Long, pageIndex: Int) :
        PageGesture(pointerId, isFinger, startTime, pageIndex) {

        private var polygon = FloatArray(256)
        private var size = 0
        private val screenPath = Path()

        override fun move(x: Float, y: Float, pressure: Float, time: Long) {
            if (size + 2 > polygon.size) polygon = polygon.copyOf(polygon.size * 2)
            polygon[size++] = localX(x)
            polygon[size++] = localY(y)
            if (size == 2) screenPath.moveTo(x, y) else screenPath.lineTo(x, y)
            samples++
        }

        override fun finish() {
            if (size < 2) return
            val points = polygon.copyOf(size)
            val bounds = HitTest.polygonBounds(points)
            val isTap = bounds.width * gestureScale < touchSlop && bounds.height * gestureScale < touchSlop
            val selected = if (isTap) {
                // Un toque selecciona el elemento de más arriba bajo el lápiz.
                val tolerance = TAP_TOLERANCE_DP * density / gestureScale
                val x = points[0]
                val y = points[1]
                page.items.lastOrNull { item ->
                    HitTest.hitsCircle(item, x, y, tolerance) || (item is Shape && item.frame.contains(x, y))
                }?.let { listOf(it) }.orEmpty()
            } else {
                page.items.filter { HitTest.insideLasso(it, points, bounds) }
            }
            if (selected.isNotEmpty()) setSelection(Selection(page.id, selected))
        }

        override fun cancel() = Unit

        override fun drawOverlay(canvas: Canvas) {
            canvas.drawPath(screenPath, lassoPaint)
        }
    }

    private inner class TransformGesture(
        pointerId: Int,
        isFinger: Boolean,
        startTime: Long,
        private val target: Selection,
        private val scaling: Boolean,
        private val startX: Float,
        private val startY: Float,
    ) : PenGesture(pointerId, isFinger, startTime) {

        private val gestureScale = scale

        override fun move(x: Float, y: Float, pressure: Float, time: Long) {
            val dx = (x - startX) / gestureScale
            val dy = (y - startY) / gestureScale
            if (scaling) {
                val b = target.bounds
                val startDistance = hypot(b.width, b.height)
                if (startDistance > 0f) {
                    val distance = hypot(b.width + dx, b.height + dy)
                    target.scale = (distance / startDistance).coerceIn(MIN_SELECTION_SCALE, MAX_SELECTION_SCALE)
                }
            } else {
                target.dx = dx
                target.dy = dy
            }
            samples++
        }

        override fun finish() = commitTransform(target)

        override fun cancel() {
            target.resetTransform()
        }
    }

    private inner class ShapeGesture(pointerId: Int, isFinger: Boolean, startTime: Long, pageIndex: Int) :
        PageGesture(pointerId, isFinger, startTime, pageIndex) {

        private var startXLocal = Float.NaN
        private var startYLocal = 0f
        private var endXLocal = 0f
        private var endYLocal = 0f
        private var previewShape: Shape? = null
        private var previewGeometry: ItemGeometry? = null

        override fun move(x: Float, y: Float, pressure: Float, time: Long) {
            val lx = localX(x)
            val ly = localY(y)
            if (startXLocal.isNaN()) {
                startXLocal = lx
                startYLocal = ly
            }
            endXLocal = lx
            endYLocal = ly
            samples++
            val dragPx = hypot(endXLocal - startXLocal, endYLocal - startYLocal) * gestureScale
            if (dragPx >= touchSlop) {
                val shape = buildShape(final = false)
                previewShape = shape
                previewGeometry = InkRenderer.geometry(shape)
            }
        }

        fun drawPreview(canvas: Canvas) {
            val shape = previewShape ?: return
            val geometry = previewGeometry ?: return
            InkRenderer.draw(canvas, shape, geometry, paints)
        }

        private fun buildShape(final: Boolean): Shape {
            val kind = config.shapeKind
            var x1 = startXLocal
            var y1 = startYLocal
            var x2 = endXLocal
            var y2 = endYLocal
            val dragPx = hypot(x2 - x1, y2 - y1) * gestureScale
            if (final && dragPx < touchSlop) {
                // Un toque inserta la figura con un tamaño predeterminado, centrada donde se tocó.
                val (w, h) = defaultSize(kind)
                if (kind.isLinear) {
                    x1 -= w / 2f
                    x2 = x1 + w
                    y2 = y1
                } else {
                    x1 -= w / 2f
                    y1 -= h / 2f
                    x2 = x1 + w
                    y2 = y1 + h
                }
            } else if (kind.isLinear) {
                val (sx, sy) = ShapeGeometry.snapLine(x1, y1, x2, y2)
                x2 = sx
                y2 = sy
            }
            val shape = Shape(
                id = InkIds.next(),
                kind = kind,
                color = config.penColor,
                width = max(config.penWidth, MIN_SHAPE_WIDTH),
                x1 = x1,
                y1 = y1,
                x2 = x2,
                y2 = y2,
                flags = if (kind.isAxes) config.shapeFlags else 0,
            )
            return if (final) ShapeGeometry.snapAxesToGrid(shape) else shape
        }

        override fun finish() {
            if (startXLocal.isNaN()) return
            val shape = buildShape(final = true)
            document?.addItems(page.id, listOf(shape))
            // La figura nueva queda seleccionada para ajustarla de inmediato.
            setSelection(Selection(page.id, listOf(shape)))
        }

        override fun cancel() = Unit
    }

    /** Trazo en curso, en coordenadas de su página. */
    private inner class LiveStroke(val tool: InkTool, val color: Int, val baseWidth: Float) {
        private var points = FloatArray(Stroke.POINT_STRIDE * 256)
        private var widths = FloatArray(256)
        var count = 0
            private set

        private val chunks = ArrayList<Path>()
        private var chunkStart = 0
        private val tail = Path()
        private val tailSink = AndroidPathSink(tail)
        private var scratchPoints = FloatArray(Stroke.POINT_STRIDE * (CHUNK + 8))
        private var scratchWidths = FloatArray(CHUNK + 8)

        var hasPrediction = false
        var predictedX = 0f
        var predictedY = 0f

        fun add(x: Float, y: Float, pressure: Float) {
            if (count + 1 > widths.size) {
                points = points.copyOf(points.size * 2)
                widths = widths.copyOf(widths.size * 2)
            }
            val o = count * Stroke.POINT_STRIDE
            points[o] = x
            points[o + 1] = y
            points[o + 2] = pressure
            val previous = if (count > 0) widths[count - 1] else 0f
            widths[count] = StrokeGeometry.nextWidth(previous, pressure, baseWidth, count == 0)
            count++

            // Congela un tramo cuando ya se conoce el punto siguiente a su final (su normal no cambiará).
            if (tool == InkTool.PEN && count - 1 - chunkStart >= CHUNK + 1) {
                val path = Path()
                StrokeGeometry.emitOutline(points, widths, count, chunkStart, chunkStart + CHUNK, AndroidPathSink(path))
                chunks += path
                chunkStart += CHUNK
            }
        }

        fun draw(canvas: Canvas) {
            if (count == 0) return
            rebuildTail()
            when (tool) {
                InkTool.PEN -> {
                    paints.pen.color = color
                    for (chunk in chunks) canvas.drawPath(chunk, paints.pen)
                    canvas.drawPath(tail, paints.pen)
                }

                InkTool.HIGHLIGHTER -> {
                    InkRenderer.applyHighlighter(paints.highlighter, color, baseWidth)
                    canvas.drawPath(tail, paints.highlighter)
                }
            }
        }

        /** Reconstruye el último tramo, más el punto predicho. */
        private fun rebuildTail() {
            tail.rewind()
            val from = if (tool == InkTool.PEN) chunkStart else 0
            // Un punto de contexto antes del tramo para que la normal del inicio coincida con la del tramo anterior.
            val context = if (from > 0) 1 else 0
            val real = count - from + context
            val total = real + if (hasPrediction) 1 else 0
            if (total * Stroke.POINT_STRIDE > scratchPoints.size) {
                scratchPoints = FloatArray(total * Stroke.POINT_STRIDE * 2)
                scratchWidths = FloatArray(total * 2)
            }
            System.arraycopy(points, (from - context) * Stroke.POINT_STRIDE, scratchPoints, 0, real * Stroke.POINT_STRIDE)
            System.arraycopy(widths, from - context, scratchWidths, 0, real)
            if (hasPrediction) {
                val o = real * Stroke.POINT_STRIDE
                scratchPoints[o] = predictedX
                scratchPoints[o + 1] = predictedY
                scratchPoints[o + 2] = points[(count - 1) * Stroke.POINT_STRIDE + 2]
                scratchWidths[real] = widths[count - 1]
            }
            when (tool) {
                InkTool.PEN -> StrokeGeometry.emitOutline(scratchPoints, scratchWidths, total, context, total - 1, tailSink)
                InkTool.HIGHLIGHTER -> StrokeGeometry.emitCenterline(scratchPoints, total, 0, total - 1, tailSink)
            }
        }

        fun toStroke(): Stroke = Stroke(InkIds.next(), tool, color, baseWidth, points.copyOf(count * Stroke.POINT_STRIDE))
    }

    private companion object {
        const val CHUNK = 64
        const val PAGE_GAP = 16f
        const val PAGE_PADDING_DP = 20f
        const val DEFAULT_PAGE_WIDTH = 612f
        const val MIN_ZOOM = 0.35f
        const val MAX_ZOOM = 6f
        const val DETAIL_THRESHOLD = 1.15f
        const val TILE_DELAY_MS = 140L
        const val MAX_CACHED_PAGES = 10
        const val CACHE_MARGIN = 3

        /** Distancia mínima entre puntos guardados, en píxeles de pantalla. */
        const val MIN_SEGMENT_PX = 0.75f
        const val PREDICTION_MAX_DP = 18f

        const val FINGER_CONVERT_MS = 220L
        const val FINGER_CONVERT_SAMPLES = 8
        const val MULTI_TAP_MS = 280L

        const val HANDLE_RADIUS_DP = 8f
        const val HANDLE_TOUCH_DP = 28f
        const val SELECTION_MARGIN_DP = 6f
        const val TAP_TOLERANCE_DP = 8f
        const val MIN_SELECTION_SCALE = 0.2f
        const val MAX_SELECTION_SCALE = 8f
        const val DUPLICATE_OFFSET = 14f
        const val MIN_SHAPE_WIDTH = 0.8f

        const val DESK = 0xFF1B1B1F.toInt()
        const val ACCENT = 0xFF8FB8FF.toInt()
        const val MISSING_PDF = "PDF no disponible"

        fun defaultSize(kind: ShapeKind): Pair<Float, Float> = when (kind) {
            ShapeKind.LINE, ShapeKind.ARROW -> 120f to 0f
            ShapeKind.RECTANGLE -> 120f to 80f
            ShapeKind.ELLIPSE -> 100f to 100f
            ShapeKind.TRIANGLE -> 110f to 95f
            ShapeKind.AXES -> ShapeGeometry.AXIS_SPACING * 15f to ShapeGeometry.AXIS_SPACING * 15f
            ShapeKind.AXES_QUADRANT -> ShapeGeometry.AXIS_SPACING * 13f to ShapeGeometry.AXIS_SPACING * 13f
        }
    }
}
