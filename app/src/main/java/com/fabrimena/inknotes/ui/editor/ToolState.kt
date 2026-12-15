package com.fabrimena.inknotes.ui.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fabrimena.inknotes.data.settings.ToolPresets
import com.fabrimena.inknotes.data.settings.ToolSettings
import com.fabrimena.inknotes.domain.ink.Shape
import com.fabrimena.inknotes.domain.ink.ShapeKind
import com.fabrimena.inknotes.ui.canvas.CanvasConfig
import com.fabrimena.inknotes.ui.canvas.EditorTool

/** Estado de la barra de herramientas. Cada cambio recompone solo la barra y actualiza la configuración del lienzo. */
@Stable
class ToolState(initial: ToolSettings) {
    var tool by mutableStateOf(initial.tool)
    var penColors by mutableStateOf(initial.penColors)
    var penColor by mutableIntStateOf(initial.penColor)
    var penWidthIndex by mutableIntStateOf(initial.penWidthIndex)
    var highlighterColors by mutableStateOf(initial.highlighterColors)
    var highlighterColor by mutableIntStateOf(initial.highlighterColor)
    var highlighterWidthIndex by mutableIntStateOf(initial.highlighterWidthIndex)
    var eraserSizeIndex by mutableIntStateOf(initial.eraserSizeIndex)
    var shapeKind by mutableStateOf(initial.shapeKind)
    var axesGrid by mutableStateOf(initial.axesGrid)
    var axesLabels by mutableStateOf(initial.axesLabels)
    var fingerDrawing by mutableStateOf(initial.fingerDrawing)
    var pressureEnabled by mutableStateOf(initial.pressureEnabled)

    /** El marcador tiene su propia paleta; la pluma y las figuras comparten la de la pluma. */
    val usesHighlighterColors: Boolean get() = tool == EditorTool.HIGHLIGHTER

    val activeColors: List<Int> get() = if (usesHighlighterColors) highlighterColors else penColors
    val activeColor: Int get() = if (usesHighlighterColors) highlighterColor else penColor

    fun selectColor(color: Int) {
        if (usesHighlighterColors) highlighterColor = color else penColor = color
    }

    /** Un color elegido en el selector completo entra al inicio de los colores rápidos y queda activo. */
    fun pickCustomColor(color: Int) {
        val current = activeColors
        if (color !in current) {
            val updated = (listOf(color) + current).take(current.size)
            if (usesHighlighterColors) highlighterColors = updated else penColors = updated
        }
        selectColor(color)
    }

    fun canvasConfig(density: Float): CanvasConfig = CanvasConfig(
        tool = tool,
        penColor = penColor,
        penWidth = ToolPresets.PEN_WIDTHS[penWidthIndex],
        highlighterColor = highlighterColor,
        highlighterWidth = ToolPresets.HIGHLIGHTER_WIDTHS[highlighterWidthIndex],
        eraserRadiusPx = ToolPresets.ERASER_RADII_DP[eraserSizeIndex] * density,
        shapeKind = shapeKind,
        shapeFlags = (if (axesGrid) Shape.FLAG_GRID else 0) or (if (axesLabels) Shape.FLAG_LABELS else 0),
        fingerDrawing = fingerDrawing,
        pressureEnabled = pressureEnabled,
    )

    fun snapshot(): ToolSettings = ToolSettings(
        tool = tool,
        penColors = penColors,
        penColor = penColor,
        penWidthIndex = penWidthIndex,
        highlighterColors = highlighterColors,
        highlighterColor = highlighterColor,
        highlighterWidthIndex = highlighterWidthIndex,
        eraserSizeIndex = eraserSizeIndex,
        shapeKind = shapeKind,
        axesGrid = axesGrid,
        axesLabels = axesLabels,
        fingerDrawing = fingerDrawing,
        pressureEnabled = pressureEnabled,
    )

    fun selectShape(kind: ShapeKind) {
        shapeKind = kind
        tool = EditorTool.SHAPE
    }
}
