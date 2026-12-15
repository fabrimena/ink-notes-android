package com.fabrimena.inknotes.ui.canvas

import com.fabrimena.inknotes.domain.ink.ShapeKind

/** Herramienta activa del editor. */
enum class EditorTool {
    PEN,
    HIGHLIGHTER,
    ERASER,
    SELECT,
    SHAPE,
}

/** Lo que el lienzo necesita saber de la barra de herramientas. Es inmutable: cada cambio crea una copia. */
data class CanvasConfig(
    val tool: EditorTool = EditorTool.PEN,
    val penColor: Int = 0xFF1A1A1A.toInt(),
    val penWidth: Float = 1.5f,
    val highlighterColor: Int = 0xFFFFEB3B.toInt(),
    val highlighterWidth: Float = 12f,
    /** Radio del borrador en píxeles de pantalla: borra lo mismo sin importar el zoom. */
    val eraserRadiusPx: Float = 24f,
    val shapeKind: ShapeKind = ShapeKind.AXES,
    val shapeFlags: Int = 0,
    /** Si es falso, el dedo solo desplaza y hace zoom; dibujar queda para el lápiz. */
    val fingerDrawing: Boolean = false,
    val pressureEnabled: Boolean = true,
)

/** Zoom y posición del lienzo, para restaurarlos al volver a la pantalla. */
data class ViewportState(
    /** Zoom relativo al ancho de la página (1 = la página llena el ancho). */
    val zoom: Float,
    /** Punto del documento que estaba en la esquina superior izquierda, en unidades de página. */
    val docX: Float,
    val docY: Float,
)
