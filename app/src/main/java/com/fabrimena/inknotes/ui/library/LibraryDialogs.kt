package com.fabrimena.inknotes.ui.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fabrimena.inknotes.R
import com.fabrimena.inknotes.data.local.FolderEntity
import com.fabrimena.inknotes.domain.ink.PageTemplate
import com.fabrimena.inknotes.ui.components.TextInputDialog
import com.fabrimena.inknotes.ui.theme.Accent
import com.fabrimena.inknotes.ui.theme.Outline
import com.fabrimena.inknotes.ui.theme.SurfaceRaised
import com.fabrimena.inknotes.ui.theme.TextMuted
import com.fabrimena.inknotes.ui.theme.TextPrimary
import com.fabrimena.inknotes.ui.theme.TextSecondary

/** Nombre del cuaderno nuevo y la plantilla de sus páginas. */
@Composable
fun NewNotebookDialog(onConfirm: (String, PageTemplate) -> Unit, onDismiss: () -> Unit) {
    var template by remember { mutableStateOf(PageTemplate.GRID) }
    TextInputDialog(
        title = stringResource(R.string.dialog_new_notebook),
        initialValue = stringResource(R.string.default_notebook_title),
        confirmLabel = stringResource(R.string.action_create),
        onConfirm = { onConfirm(it, template) },
        onDismiss = onDismiss,
        extraContent = {
            Text(
                stringResource(R.string.template_label),
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
                modifier = Modifier.padding(top = 18.dp, bottom = 10.dp),
            )
            TemplatePicker(selected = template, onSelect = { template = it })
        },
    )
}

@Composable
fun TemplatePicker(selected: PageTemplate, onSelect: (PageTemplate) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTemplate.entries.forEach { option ->
            val isSelected = option == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TemplatePreview(
                    template = option,
                    modifier = Modifier
                        .size(width = 48.dp, height = 62.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White)
                        .border(if (isSelected) 2.dp else 1.dp, if (isSelected) Accent else Outline, RoundedCornerShape(6.dp))
                        .clickable { onSelect(option) },
                )
                Text(
                    templateName(option),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) Accent else TextMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
fun templateName(template: PageTemplate): String = stringResource(
    when (template) {
        PageTemplate.BLANK -> R.string.template_blank
        PageTemplate.LINED -> R.string.template_lined
        PageTemplate.GRID -> R.string.template_grid
        PageTemplate.DOTS -> R.string.template_dots
    },
)

/** Vista previa en miniatura de una plantilla. */
@Composable
private fun TemplatePreview(template: PageTemplate, modifier: Modifier) {
    val line = Color(0xFFC6D2E1)
    val dot = Color(0xFFA9B4C4)
    Canvas(modifier = modifier) {
        val step = size.width / 7f
        when (template) {
            PageTemplate.BLANK -> Unit
            PageTemplate.LINED -> {
                var y = step * 1.6f
                while (y < size.height) {
                    drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f)
                    y += step
                }
            }

            PageTemplate.GRID -> {
                var x = step
                while (x < size.width) {
                    drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.2f)
                    x += step
                }
                var y = step
                while (y < size.height) {
                    drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.2f)
                    y += step
                }
            }

            PageTemplate.DOTS -> {
                var y = step
                while (y < size.height) {
                    var x = step
                    while (x < size.width) {
                        drawCircle(dot, radius = 1.6f, center = Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
        }
    }
}

/** Destino al mover: la raíz o una carpeta, con sangría según su profundidad. */
private data class Destination(val folder: FolderEntity?, val depth: Int)

/**
 * Elegir a dónde mover una carpeta o documento. Para una carpeta se ocultan ella misma y sus
 * subcarpetas, porque no se puede mover dentro de sí misma.
 */
@Composable
fun MoveDialog(
    folders: List<FolderEntity>,
    currentParent: Long?,
    excludedFolder: Long?,
    onMove: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    val destinations = remember(folders, excludedFolder) { buildDestinations(folders, excludedFolder) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_move), color = TextPrimary) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(destinations, key = { it.folder?.id ?: -1L }) { destination ->
                    val id = destination.folder?.id
                    val isCurrent = id == currentParent
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isCurrent) { onMove(id) }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.width((destination.depth * 20).dp))
                        Icon(
                            if (destination.folder == null) Icons.Filled.Home else Icons.Filled.Folder,
                            contentDescription = null,
                            tint = if (isCurrent) TextMuted else Accent,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            destination.folder?.name ?: stringResource(R.string.library_title),
                            color = if (isCurrent) TextMuted else TextPrimary,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (isCurrent) {
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.move_current), color = TextMuted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), color = TextSecondary) }
        },
        containerColor = SurfaceRaised,
    )
}

private fun buildDestinations(folders: List<FolderEntity>, excluded: Long?): List<Destination> {
    val children = folders.groupBy { it.parentId }.mapValues { (_, list) -> list.sortedBy { it.name.lowercase() } }
    val result = ArrayList<Destination>()
    result += Destination(null, 0)
    fun visit(parent: Long?, depth: Int) {
        for (folder in children[parent].orEmpty()) {
            if (folder.id == excluded) continue
            result += Destination(folder, depth)
            visit(folder.id, depth + 1)
        }
    }
    visit(null, 1)
    return result
}
