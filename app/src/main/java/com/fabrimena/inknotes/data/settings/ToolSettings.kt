package com.fabrimena.inknotes.data.settings

import android.content.Context
import androidx.core.content.edit
import com.fabrimena.inknotes.domain.ink.ShapeKind
import com.fabrimena.inknotes.ui.canvas.EditorTool

/** Configuración de las herramientas que se conserva entre sesiones. */
data class ToolSettings(
    val tool: EditorTool,
    val penColors: List<Int>,
    val penColor: Int,
    val penWidthIndex: Int,
    val highlighterColors: List<Int>,
    val highlighterColor: Int,
    val highlighterWidthIndex: Int,
    val eraserSizeIndex: Int,
    val shapeKind: ShapeKind,
    val axesGrid: Boolean,
    val axesLabels: Boolean,
    val fingerDrawing: Boolean,
    val pressureEnabled: Boolean,
)

/** Guarda [ToolSettings] en SharedPreferences: son pocos valores y se leen una vez al abrir el editor. */
class ToolSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun load(): ToolSettings {
        val penColors = colors(KEY_PEN_COLORS, ToolPresets.PEN_COLORS)
        val highlighterColors = colors(KEY_HL_COLORS, ToolPresets.HIGHLIGHTER_COLORS)
        return ToolSettings(
            tool = enumOrDefault(prefs.getString(KEY_TOOL, null), EditorTool.PEN),
            penColors = penColors,
            penColor = prefs.getInt(KEY_PEN_COLOR, penColors.first()),
            penWidthIndex = prefs.getInt(KEY_PEN_WIDTH, 1).coerceIn(ToolPresets.PEN_WIDTHS.indices),
            highlighterColors = highlighterColors,
            highlighterColor = prefs.getInt(KEY_HL_COLOR, highlighterColors.first()),
            highlighterWidthIndex = prefs.getInt(KEY_HL_WIDTH, 1).coerceIn(ToolPresets.HIGHLIGHTER_WIDTHS.indices),
            eraserSizeIndex = prefs.getInt(KEY_ERASER, 1).coerceIn(ToolPresets.ERASER_RADII_DP.indices),
            shapeKind = enumOrDefault(prefs.getString(KEY_SHAPE, null), ShapeKind.AXES),
            axesGrid = prefs.getBoolean(KEY_AXES_GRID, true),
            axesLabels = prefs.getBoolean(KEY_AXES_LABELS, true),
            fingerDrawing = prefs.getBoolean(KEY_FINGER, false),
            pressureEnabled = prefs.getBoolean(KEY_PRESSURE, true),
        )
    }

    fun save(settings: ToolSettings) {
        prefs.edit {
            putString(KEY_TOOL, settings.tool.name)
            putString(KEY_PEN_COLORS, settings.penColors.joinToString(","))
            putInt(KEY_PEN_COLOR, settings.penColor)
            putInt(KEY_PEN_WIDTH, settings.penWidthIndex)
            putString(KEY_HL_COLORS, settings.highlighterColors.joinToString(","))
            putInt(KEY_HL_COLOR, settings.highlighterColor)
            putInt(KEY_HL_WIDTH, settings.highlighterWidthIndex)
            putInt(KEY_ERASER, settings.eraserSizeIndex)
            putString(KEY_SHAPE, settings.shapeKind.name)
            putBoolean(KEY_AXES_GRID, settings.axesGrid)
            putBoolean(KEY_AXES_LABELS, settings.axesLabels)
            putBoolean(KEY_FINGER, settings.fingerDrawing)
            putBoolean(KEY_PRESSURE, settings.pressureEnabled)
        }
    }

    private fun colors(key: String, defaults: List<Int>): List<Int> {
        val saved = prefs.getString(key, null)?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        return if (saved.size == defaults.size) saved else defaults
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default

    private companion object {
        const val NAME = "tools"
        const val KEY_TOOL = "tool"
        const val KEY_PEN_COLORS = "pen_colors"
        const val KEY_PEN_COLOR = "pen_color"
        const val KEY_PEN_WIDTH = "pen_width"
        const val KEY_HL_COLORS = "highlighter_colors"
        const val KEY_HL_COLOR = "highlighter_color"
        const val KEY_HL_WIDTH = "highlighter_width"
        const val KEY_ERASER = "eraser_size"
        const val KEY_SHAPE = "shape_kind"
        const val KEY_AXES_GRID = "axes_grid"
        const val KEY_AXES_LABELS = "axes_labels"
        const val KEY_FINGER = "finger_drawing"
        const val KEY_PRESSURE = "pressure"
    }
}

/** Valores predeterminados de las herramientas. */
object ToolPresets {
    /** Grosor de la pluma en puntos: fino, medio y grueso. */
    val PEN_WIDTHS = listOf(0.9f, 1.6f, 2.8f)

    val HIGHLIGHTER_WIDTHS = listOf(7f, 12f, 18f)

    /** Radio del borrador en dp de pantalla. */
    val ERASER_RADII_DP = listOf(8f, 16f, 30f)

    val PEN_COLORS = listOf(
        0xFF1A1A1A, 0xFF1E3A8A, 0xFFD32F2F, 0xFF2E7D32, 0xFF6A1B9A, 0xFFEF6C00,
    ).map { it.toInt() }

    val HIGHLIGHTER_COLORS = listOf(
        0xFFFFEB3B, 0xFFA5F28F, 0xFFFF8AB8, 0xFF80D8FF, 0xFFFFB74D, 0xFFCE93D8,
    ).map { it.toInt() }

    /** Colores del selector completo de la pluma (y de las figuras). */
    val PEN_PALETTE = listOf(
        0xFF000000, 0xFF1A1A1A, 0xFF424242, 0xFF757575, 0xFF9E9E9E, 0xFFBDBDBD,
        0xFF0D47A1, 0xFF1E3A8A, 0xFF1565C0, 0xFF1E88E5, 0xFF039BE5, 0xFF00ACC1,
        0xFF00695C, 0xFF00897B, 0xFF2E7D32, 0xFF43A047, 0xFF7CB342, 0xFFC0CA33,
        0xFFB71C1C, 0xFFD32F2F, 0xFFE53935, 0xFFF4511E, 0xFFEF6C00, 0xFFFB8C00,
        0xFF4A148C, 0xFF6A1B9A, 0xFF8E24AA, 0xFFAD1457, 0xFFD81B60, 0xFF5D4037,
    ).map { it.toInt() }

    val HIGHLIGHTER_PALETTE = listOf(
        0xFFFFEB3B, 0xFFFFF176, 0xFFFFD54F, 0xFFFFB74D, 0xFFFF8A65, 0xFFFF8AB8,
        0xFFF48FB1, 0xFFCE93D8, 0xFFB39DDB, 0xFF9FA8DA, 0xFF80D8FF, 0xFF80DEEA,
        0xFF80CBC4, 0xFFA5F28F, 0xFFC5E1A5, 0xFFE6EE9C, 0xFFBCAAA4, 0xFFCFD8DC,
    ).map { it.toInt() }
}
