package com.fabrimena.inknotes.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.HighlightAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fabrimena.inknotes.R
import com.fabrimena.inknotes.data.settings.ToolPresets
import com.fabrimena.inknotes.domain.ink.ShapeKind
import com.fabrimena.inknotes.ui.canvas.EditorTool
import com.fabrimena.inknotes.ui.components.ToolIcons
import com.fabrimena.inknotes.ui.theme.Accent
import com.fabrimena.inknotes.ui.theme.OnAccent
import com.fabrimena.inknotes.ui.theme.Outline
import com.fabrimena.inknotes.ui.theme.SurfaceRaised
import com.fabrimena.inknotes.ui.theme.TextMuted
import com.fabrimena.inknotes.ui.theme.TextPrimary
import com.fabrimena.inknotes.ui.theme.TextSecondary

/**
 * Segunda fila de la barra: herramientas y, a la derecha, las opciones de la herramienta activa
 * (colores y grosores, tamaño del borrador o acciones de la selección).
 */
@Composable
fun EditorToolbar(
    tools: ToolState,
    hasSelection: Boolean,
    onOpenColorPicker: () -> Unit,
    onDuplicateSelection: () -> Unit,
    onDeleteSelection: () -> Unit,
    onClearSelection: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ToolButton(ToolIcons.Pen, stringResource(R.string.tool_pen), tools.tool == EditorTool.PEN) {
            tools.tool = EditorTool.PEN
        }
        ToolButton(ToolIcons.Highlighter, stringResource(R.string.tool_highlighter), tools.tool == EditorTool.HIGHLIGHTER) {
            tools.tool = EditorTool.HIGHLIGHTER
        }
        ToolButton(ToolIcons.Eraser, stringResource(R.string.tool_eraser), tools.tool == EditorTool.ERASER) {
            tools.tool = EditorTool.ERASER
        }
        ToolButton(Icons.Filled.HighlightAlt, stringResource(R.string.tool_select), tools.tool == EditorTool.SELECT) {
            tools.tool = EditorTool.SELECT
        }
        ShapeToolButton(tools)

        ToolbarDivider()

        when (tools.tool) {
            EditorTool.PEN, EditorTool.SHAPE -> {
                ColorSwatches(tools.penColors, tools.penColor, highlighter = false, onSelect = tools::selectColor)
                AddColorButton(onOpenColorPicker)
                ToolbarDivider()
                SizePicker(
                    dotSizes = listOf(5.dp, 8.dp, 12.dp),
                    selected = tools.penWidthIndex,
                    label = R.string.size_label,
                    onSelect = { tools.penWidthIndex = it },
                )
            }

            EditorTool.HIGHLIGHTER -> {
                ColorSwatches(tools.highlighterColors, tools.highlighterColor, highlighter = true, onSelect = tools::selectColor)
                AddColorButton(onOpenColorPicker)
                ToolbarDivider()
                SizePicker(
                    dotSizes = listOf(8.dp, 12.dp, 17.dp),
                    selected = tools.highlighterWidthIndex,
                    label = R.string.size_label,
                    onSelect = { tools.highlighterWidthIndex = it },
                )
            }

            EditorTool.ERASER -> SizePicker(
                dotSizes = listOf(7.dp, 12.dp, 19.dp),
                selected = tools.eraserSizeIndex,
                label = R.string.eraser_size_label,
                outlined = true,
                onSelect = { tools.eraserSizeIndex = it },
            )

            EditorTool.SELECT -> if (!hasSelection) {
                Text(
                    stringResource(R.string.select_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }

        if (hasSelection && (tools.tool == EditorTool.SELECT || tools.tool == EditorTool.SHAPE)) {
            ToolbarDivider()
            ActionChip(Icons.Filled.ContentCopy, stringResource(R.string.action_duplicate), onDuplicateSelection)
            ActionChip(Icons.Filled.Delete, stringResource(R.string.action_delete), onDeleteSelection, destructive = true)
            ActionChip(Icons.Filled.Check, stringResource(R.string.action_done), onClearSelection)
        }
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Accent else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) OnAccent else TextSecondary, modifier = Modifier.size(24.dp))
    }
}

/** Botón de figuras: muestra la figura elegida y abre el menú con todas. */
@Composable
private fun ShapeToolButton(tools: ToolState) {
    var menuOpen by remember { mutableStateOf(false) }
    val selected = tools.tool == EditorTool.SHAPE
    Box {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) Accent else Color.Transparent)
                .clickable {
                    tools.tool = EditorTool.SHAPE
                    menuOpen = true
                },
            contentAlignment = Alignment.Center,
        ) {
            ShapeIcon(tools.shapeKind, color = if (selected) OnAccent else TextSecondary, size = 24.dp)
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            ShapeKind.entries.forEach { kind ->
                DropdownMenuItem(
                    leadingIcon = { ShapeIcon(kind, color = if (kind == tools.shapeKind) Accent else TextSecondary, size = 22.dp) },
                    text = { Text(shapeName(kind), color = if (kind == tools.shapeKind) Accent else TextPrimary) },
                    onClick = {
                        tools.selectShape(kind)
                        menuOpen = false
                    },
                )
            }
            HorizontalDivider(color = Outline)
            Text(
                stringResource(R.string.axes_options),
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            CheckItem(stringResource(R.string.axes_grid), tools.axesGrid) { tools.axesGrid = !tools.axesGrid }
            CheckItem(stringResource(R.string.axes_labels), tools.axesLabels) { tools.axesLabels = !tools.axesLabels }
        }
    }
}

@Composable
private fun CheckItem(label: String, checked: Boolean, onToggle: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = TextPrimary) },
        trailingIcon = {
            if (checked) Icon(Icons.Filled.Check, contentDescription = null, tint = Accent) else Spacer(Modifier.width(24.dp))
        },
        onClick = onToggle,
    )
}

@Composable
private fun shapeName(kind: ShapeKind): String = stringResource(
    when (kind) {
        ShapeKind.LINE -> R.string.shape_line
        ShapeKind.ARROW -> R.string.shape_arrow
        ShapeKind.RECTANGLE -> R.string.shape_rectangle
        ShapeKind.ELLIPSE -> R.string.shape_ellipse
        ShapeKind.TRIANGLE -> R.string.shape_triangle
        ShapeKind.AXES -> R.string.shape_axes
        ShapeKind.AXES_QUADRANT -> R.string.shape_axes_quadrant
    },
)

/** Dibujo pequeño de cada figura para el botón y el menú. */
@Composable
private fun ShapeIcon(kind: ShapeKind, color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        val m = w * 0.14f
        when (kind) {
            ShapeKind.LINE -> drawLine(color, Offset(m, h - m), Offset(w - m, m), strokeWidth = stroke.width, cap = StrokeCap.Round)
            ShapeKind.ARROW -> {
                drawLine(color, Offset(m, h - m), Offset(w - m, m), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawPath(
                    Path().apply {
                        moveTo(w - m - w * 0.32f, m)
                        lineTo(w - m, m)
                        lineTo(w - m, m + h * 0.32f)
                    },
                    color,
                    style = stroke,
                )
            }

            ShapeKind.RECTANGLE -> drawRect(color, Offset(m, m + h * 0.1f), Size(w - 2 * m, h - 2 * m - h * 0.2f), style = stroke)
            ShapeKind.ELLIPSE -> drawOval(color, Offset(m, m), Size(w - 2 * m, h - 2 * m), style = stroke)
            ShapeKind.TRIANGLE -> drawPath(
                Path().apply {
                    moveTo(w / 2f, m)
                    lineTo(w - m, h - m)
                    lineTo(m, h - m)
                    close()
                },
                color,
                style = stroke,
            )

            ShapeKind.AXES -> drawAxesIcon(color, stroke, centered = true)
            ShapeKind.AXES_QUADRANT -> drawAxesIcon(color, stroke, centered = false)
        }
    }
}

private fun DrawScope.drawAxesIcon(color: Color, stroke: Stroke, centered: Boolean) {
    val w = size.width
    val h = size.height
    val m = w * 0.1f
    val ox = if (centered) w / 2f else m * 2f
    val oy = if (centered) h / 2f else h - m * 2f
    val startX = if (centered) m else ox
    val startY = if (centered) h - m else oy
    drawLine(color, Offset(startX, oy), Offset(w - m, oy), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(color, Offset(ox, startY), Offset(ox, m), strokeWidth = stroke.width, cap = StrokeCap.Round)
    val tick = w * 0.07f
    var x = ox + w * 0.18f
    while (x < w - m * 2f) {
        drawLine(color, Offset(x, oy - tick), Offset(x, oy + tick), strokeWidth = stroke.width * 0.7f)
        x += w * 0.18f
    }
    var y = oy - h * 0.18f
    while (y > m * 2f) {
        drawLine(color, Offset(ox - tick, y), Offset(ox + tick, y), strokeWidth = stroke.width * 0.7f)
        y -= h * 0.18f
    }
}

@Composable
private fun ColorSwatches(colors: List<Int>, selected: Int, highlighter: Boolean, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        colors.forEach { color -> Swatch(color, color == selected, highlighter) { onSelect(color) } }
        if (selected !in colors) Swatch(selected, true, highlighter) {}
    }
}

@Composable
private fun Swatch(color: Int, selected: Boolean, highlighter: Boolean, onClick: () -> Unit) {
    val fill = Color(color)
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .border(2.dp, if (selected) Accent else Color.Transparent, CircleShape)
            .padding(4.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, Outline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected && !highlighter) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = if (fill.luminance() > 0.5f) Color.Black else Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun AddColorButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(start = 2.dp)
            .size(30.dp)
            .clip(CircleShape)
            .border(1.dp, Outline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_more_colors), tint = TextSecondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SizePicker(
    dotSizes: List<Dp>,
    selected: Int,
    @StringRes label: Int,
    onSelect: (Int) -> Unit,
    outlined: Boolean = false,
) {
    val description = stringResource(label)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        dotSizes.forEachIndexed { index, dot ->
            val isSelected = index == selected
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) SurfaceRaised else Color.Transparent)
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                val tint = if (isSelected) TextPrimary else TextMuted
                Box(
                    modifier = Modifier
                        .size(dot)
                        .clip(CircleShape)
                        .then(if (outlined) Modifier.border(1.5.dp, tint, CircleShape) else Modifier.background(tint)),
                )
            }
        }
        Text(description, style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun ActionChip(icon: ImageVector, label: String, onClick: () -> Unit, destructive: Boolean = false) {
    val color = if (destructive) MaterialTheme.colorScheme.error else TextPrimary
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceRaised)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ToolbarDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .width(1.dp)
            .height(28.dp)
            .background(Outline),
    )
}

/** Selector completo de colores de la pluma o del marcador. */
@Composable
fun ColorPickerDialog(highlighter: Boolean, selected: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    val palette = if (highlighter) ToolPresets.HIGHLIGHTER_PALETTE else ToolPresets.PEN_PALETTE
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(if (highlighter) R.string.colors_highlighter else R.string.colors_pen),
                color = TextPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                palette.chunked(COLUMNS).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { color -> Swatch(color, color == selected, highlighter) { onSelect(color) } }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close), color = TextSecondary) }
        },
        containerColor = SurfaceRaised,
    )
}

private const val COLUMNS = 6
