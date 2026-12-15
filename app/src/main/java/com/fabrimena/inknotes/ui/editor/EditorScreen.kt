package com.fabrimena.inknotes.ui.editor

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fabrimena.inknotes.R
import com.fabrimena.inknotes.domain.ink.PageTemplate
import com.fabrimena.inknotes.ui.appViewModel
import com.fabrimena.inknotes.ui.canvas.CanvasConfig
import com.fabrimena.inknotes.ui.canvas.InkCanvasView
import com.fabrimena.inknotes.ui.components.ConfirmDeleteDialog
import com.fabrimena.inknotes.ui.components.TextInputDialog
import com.fabrimena.inknotes.ui.library.TemplatePicker
import com.fabrimena.inknotes.ui.theme.Accent
import com.fabrimena.inknotes.ui.theme.Background
import com.fabrimena.inknotes.ui.theme.Desk
import com.fabrimena.inknotes.ui.theme.Outline
import com.fabrimena.inknotes.ui.theme.SurfaceRaised
import com.fabrimena.inknotes.ui.theme.TextMuted
import com.fabrimena.inknotes.ui.theme.TextPrimary
import com.fabrimena.inknotes.ui.theme.TextSecondary

/** Diálogo abierto en el editor. */
private enum class EditorDialog { RENAME, TEMPLATE, DELETE_PAGE, COLOR }

/**
 * @param onBack vuelve a la biblioteca y devuelve `true` si la navegación ocurrió
 * (se ignora si ya hay una transición en curso).
 */
@Composable
fun EditorRoute(documentId: Long, onBack: () -> Boolean) {
    val viewModel = appViewModel {
        EditorViewModel(documentId, it.documentRepository, it.thumbnails, it.pdfExporter, it.toolSettings, it.applicationScope)
    }
    val context = LocalContext.current
    var canvasView by remember { mutableStateOf<InkCanvasView?>(null) }
    var dialog by remember { mutableStateOf<EditorDialog?>(null) }

    val exit: () -> Unit = { if (onBack()) viewModel.finish() }
    BackHandler(onBack = exit)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.saveNow() }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) viewModel.exportTo(uri)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is EditorEvent.Message -> Toast.makeText(context, event.text, Toast.LENGTH_SHORT).show()
                is EditorEvent.ScrollToPage -> canvasView?.scrollToPage(event.index)
                is EditorEvent.Share -> {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        context.startActivity(Intent.createChooser(send, null))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, R.string.share_unavailable, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // Cuando la pantalla se va, se recuerda el zoom y se suelta el documento.
    DisposableEffect(Unit) {
        onDispose {
            viewModel.viewport = canvasView?.viewportState()
            canvasView?.bind(null, null)
        }
    }

    val canvasListener = remember(viewModel) {
        object : InkCanvasView.Listener {
            override fun onCurrentPageChanged(index: Int) = viewModel.onCurrentPageChanged(index)
            override fun onSelectionChanged(hasSelection: Boolean) = viewModel.onSelectionChanged(hasSelection)
            override fun onUndoGesture() = viewModel.undo()
            override fun onRedoGesture() = viewModel.redo()
        }
    }

    val density = LocalDensity.current.density
    val tools = viewModel.tools
    val config = tools.canvasConfig(density)
    val session = viewModel.session

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .systemBarsPadding(),
    ) {
        EditorTopBar(
            title = viewModel.title,
            canUndo = viewModel.canUndo,
            canRedo = viewModel.canRedo,
            fingerDrawing = tools.fingerDrawing,
            pressureEnabled = tools.pressureEnabled,
            onBack = exit,
            onRename = { dialog = EditorDialog.RENAME },
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onAddPage = viewModel::addPageAfterCurrent,
            onTemplate = { dialog = EditorDialog.TEMPLATE },
            onDeletePage = { dialog = EditorDialog.DELETE_PAGE },
            onExport = { exportLauncher.launch("${viewModel.title.ifBlank { "documento" }}.pdf") },
            onShare = viewModel::share,
            onToggleFinger = { tools.fingerDrawing = !tools.fingerDrawing },
            onTogglePressure = { tools.pressureEnabled = !tools.pressureEnabled },
        )
        EditorToolbar(
            tools = tools,
            hasSelection = viewModel.hasSelection,
            onOpenColorPicker = { dialog = EditorDialog.COLOR },
            onDuplicateSelection = { canvasView?.duplicateSelection() },
            onDeleteSelection = { canvasView?.deleteSelection() },
            onClearSelection = { canvasView?.clearSelection() },
        )
        HorizontalDivider(color = Outline)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Desk),
        ) {
            when {
                session != null -> InkCanvas(
                    session = session,
                    config = config,
                    listener = canvasListener,
                    onCreated = { view ->
                        canvasView = view
                        view.restoreViewport(viewModel.viewport)
                    },
                )

                viewModel.isMissing -> Text(
                    stringResource(R.string.document_missing),
                    color = TextMuted,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            if (viewModel.isExporting) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    color = Accent,
                    trackColor = Outline,
                )
            }
            if (viewModel.pageCount > 0) {
                PageIndicator(
                    current = viewModel.currentPage + 1,
                    total = viewModel.pageCount,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                )
            }
        }
    }

    val close = { dialog = null }
    when (dialog) {
        null -> Unit
        EditorDialog.RENAME -> TextInputDialog(
            title = stringResource(R.string.dialog_rename_document),
            initialValue = viewModel.title,
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { viewModel.rename(it); close() },
            onDismiss = close,
        )

        EditorDialog.TEMPLATE -> TemplateDialog(
            current = viewModel.currentPageTemplate(),
            isPdfPage = viewModel.currentPageIsPdf(),
            onSelect = { viewModel.setCurrentPageTemplate(it); close() },
            onDismiss = close,
        )

        EditorDialog.DELETE_PAGE -> ConfirmDeleteDialog(
            title = stringResource(R.string.dialog_delete_page, viewModel.currentPage + 1),
            onConfirm = { viewModel.deleteCurrentPage(); close() },
            onDismiss = close,
        )

        EditorDialog.COLOR -> ColorPickerDialog(
            highlighter = tools.usesHighlighterColors,
            selected = tools.activeColor,
            onSelect = { tools.pickCustomColor(it); close() },
            onDismiss = close,
        )
    }
}

/** El lienzo nativo dentro de Compose. Solo se actualiza cuando cambian el documento o la configuración. */
@Composable
private fun InkCanvas(
    session: EditorSession,
    config: CanvasConfig,
    listener: InkCanvasView.Listener,
    onCreated: (InkCanvasView) -> Unit,
) {
    AndroidView(
        factory = { context ->
            InkCanvasView(context).also { view ->
                view.listener = listener
                view.config = config
                view.bind(session.document, session.pdf)
                onCreated(view)
            }
        },
        update = { view ->
            view.config = config
            view.bind(session.document, session.pdf)
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun EditorTopBar(
    title: String,
    canUndo: Boolean,
    canRedo: Boolean,
    fingerDrawing: Boolean,
    pressureEnabled: Boolean,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onAddPage: () -> Unit,
    onTemplate: () -> Unit,
    onDeletePage: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onToggleFinger: () -> Unit,
    onTogglePressure: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = TextPrimary)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onRename)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
        IconButton(onClick = onUndo, enabled = canUndo) {
            Icon(
                Icons.AutoMirrored.Filled.Undo,
                contentDescription = stringResource(R.string.action_undo),
                tint = if (canUndo) TextPrimary else TextMuted,
            )
        }
        IconButton(onClick = onRedo, enabled = canRedo) {
            Icon(
                Icons.AutoMirrored.Filled.Redo,
                contentDescription = stringResource(R.string.action_redo),
                tint = if (canRedo) TextPrimary else TextMuted,
            )
        }
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = onAddPage) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_add_page), tint = TextPrimary)
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more), tint = TextSecondary)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuItem(stringResource(R.string.menu_add_page)) { menuOpen = false; onAddPage() }
                MenuItem(stringResource(R.string.menu_page_template)) { menuOpen = false; onTemplate() }
                MenuItem(stringResource(R.string.menu_delete_page), destructive = true) { menuOpen = false; onDeletePage() }
                HorizontalDivider(color = Outline)
                MenuItem(stringResource(R.string.menu_export_pdf)) { menuOpen = false; onExport() }
                MenuItem(stringResource(R.string.menu_share_pdf)) { menuOpen = false; onShare() }
                HorizontalDivider(color = Outline)
                MenuItem(stringResource(R.string.menu_finger_drawing), checked = fingerDrawing) { onToggleFinger() }
                MenuItem(stringResource(R.string.menu_pressure), checked = pressureEnabled) { onTogglePressure() }
                HorizontalDivider(color = Outline)
                MenuItem(stringResource(R.string.menu_rename)) { menuOpen = false; onRename() }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, destructive: Boolean = false, checked: Boolean? = null, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = if (destructive) MaterialTheme.colorScheme.error else TextPrimary) },
        trailingIcon = {
            when (checked) {
                true -> Icon(Icons.Filled.Check, contentDescription = null, tint = Accent)
                false -> Spacer(Modifier.width(24.dp))
                null -> Unit
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun PageIndicator(current: Int, total: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.page_indicator, current, total),
        style = MaterialTheme.typography.labelLarge,
        color = TextSecondary,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(SurfaceRaised.copy(alpha = 0.92f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** Plantilla de la página actual. Las páginas de un PDF no tienen plantilla. */
@Composable
private fun TemplateDialog(
    current: PageTemplate,
    isPdfPage: Boolean,
    onSelect: (PageTemplate) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.menu_page_template), color = TextPrimary) },
        text = {
            Column {
                if (isPdfPage) {
                    Text(stringResource(R.string.template_pdf_page), color = TextSecondary)
                } else {
                    TemplatePicker(selected = current, onSelect = onSelect)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close), color = TextSecondary)
            }
        },
        containerColor = SurfaceRaised,
    )
}
