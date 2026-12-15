package com.fabrimena.inknotes.ui.library

import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fabrimena.inknotes.R
import com.fabrimena.inknotes.data.local.DocumentEntity
import com.fabrimena.inknotes.data.local.DocumentKind
import com.fabrimena.inknotes.data.local.FolderEntity
import com.fabrimena.inknotes.ui.appContainer
import com.fabrimena.inknotes.ui.appViewModel
import com.fabrimena.inknotes.ui.components.ConfirmDeleteDialog
import com.fabrimena.inknotes.ui.components.TextInputDialog
import com.fabrimena.inknotes.ui.theme.Accent
import com.fabrimena.inknotes.ui.theme.Background
import com.fabrimena.inknotes.ui.theme.Outline
import com.fabrimena.inknotes.ui.theme.SurfaceCard
import com.fabrimena.inknotes.ui.theme.TextMuted
import com.fabrimena.inknotes.ui.theme.TextPrimary
import com.fabrimena.inknotes.ui.theme.TextSecondary

/** Diálogo abierto en la biblioteca. */
private sealed interface LibraryDialog {
    data object NewFolder : LibraryDialog
    data object NewNotebook : LibraryDialog
    data class RenameFolder(val folder: FolderEntity) : LibraryDialog
    data class RenameDocument(val document: DocumentEntity) : LibraryDialog
    data class MoveFolder(val folder: FolderEntity) : LibraryDialog
    data class MoveDocument(val document: DocumentEntity) : LibraryDialog
    data class DeleteFolder(val folder: FolderEntity) : LibraryDialog
    data class DeleteDocument(val document: DocumentEntity) : LibraryDialog
}

@Composable
fun LibraryRoute(
    folderId: Long?,
    onOpenFolder: (Long) -> Unit,
    onOpenDocument: (Long) -> Unit,
    onBack: () -> Boolean,
) {
    val viewModel = appViewModel { LibraryViewModel(folderId, it.libraryRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<LibraryDialog?>(null) }

    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importPdf(uri, onOpenDocument)
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                LibraryMessage.IMPORT_FAILED -> R.string.import_failed
                LibraryMessage.MOVE_INVALID -> R.string.move_invalid
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }

    // Si la carpeta abierta se borró, se vuelve a la anterior.
    LaunchedEffect(state?.missing) {
        if (state?.missing == true) onBack()
    }

    LibraryScreen(
        state = state,
        isRoot = folderId == null,
        isImporting = viewModel.isImporting,
        onBack = { onBack() },
        onNewFolder = { dialog = LibraryDialog.NewFolder },
        onNewNotebook = { dialog = LibraryDialog.NewNotebook },
        onImportPdf = { pickPdf.launch(arrayOf("application/pdf")) },
        onOpenFolder = onOpenFolder,
        onOpenDocument = onOpenDocument,
        onFolderAction = { folder, action ->
            dialog = when (action) {
                ItemAction.RENAME -> LibraryDialog.RenameFolder(folder)
                ItemAction.MOVE -> LibraryDialog.MoveFolder(folder)
                ItemAction.DELETE -> LibraryDialog.DeleteFolder(folder)
            }
        },
        onDocumentAction = { document, action ->
            dialog = when (action) {
                ItemAction.RENAME -> LibraryDialog.RenameDocument(document)
                ItemAction.MOVE -> LibraryDialog.MoveDocument(document)
                ItemAction.DELETE -> LibraryDialog.DeleteDocument(document)
            }
        },
    )

    val close = { dialog = null }
    when (val current = dialog) {
        null -> Unit
        LibraryDialog.NewFolder -> TextInputDialog(
            title = stringResource(R.string.dialog_new_folder),
            initialValue = "",
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = { viewModel.createFolder(it); close() },
            onDismiss = close,
        )

        LibraryDialog.NewNotebook -> NewNotebookDialog(
            onConfirm = { title, template ->
                close()
                viewModel.createNotebook(title, template, onOpenDocument)
            },
            onDismiss = close,
        )

        is LibraryDialog.RenameFolder -> TextInputDialog(
            title = stringResource(R.string.dialog_rename_folder),
            initialValue = current.folder.name,
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { viewModel.renameFolder(current.folder.id, it); close() },
            onDismiss = close,
        )

        is LibraryDialog.RenameDocument -> TextInputDialog(
            title = stringResource(R.string.dialog_rename_document),
            initialValue = current.document.title,
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { viewModel.renameDocument(current.document.id, it); close() },
            onDismiss = close,
        )

        is LibraryDialog.MoveFolder -> MoveDialog(
            folders = state?.allFolders.orEmpty(),
            currentParent = current.folder.parentId,
            excludedFolder = current.folder.id,
            onMove = { target -> viewModel.moveFolder(current.folder.id, target); close() },
            onDismiss = close,
        )

        is LibraryDialog.MoveDocument -> MoveDialog(
            folders = state?.allFolders.orEmpty(),
            currentParent = current.document.folderId,
            excludedFolder = null,
            onMove = { target -> viewModel.moveDocument(current.document.id, target); close() },
            onDismiss = close,
        )

        is LibraryDialog.DeleteFolder -> ConfirmDeleteDialog(
            title = stringResource(R.string.dialog_delete_folder, current.folder.name),
            message = stringResource(R.string.dialog_delete_folder_message),
            onConfirm = { viewModel.deleteFolder(current.folder.id); close() },
            onDismiss = close,
        )

        is LibraryDialog.DeleteDocument -> ConfirmDeleteDialog(
            title = stringResource(R.string.dialog_delete_document, current.document.title),
            onConfirm = { viewModel.deleteDocument(current.document.id); close() },
            onDismiss = close,
        )
    }
}

enum class ItemAction { RENAME, MOVE, DELETE }

@Composable
fun LibraryScreen(
    state: LibraryState?,
    isRoot: Boolean,
    isImporting: Boolean,
    onBack: () -> Unit,
    onNewFolder: () -> Unit,
    onNewNotebook: () -> Unit,
    onImportPdf: () -> Unit,
    onOpenFolder: (Long) -> Unit,
    onOpenDocument: (Long) -> Unit,
    onFolderAction: (FolderEntity, ItemAction) -> Unit,
    onDocumentAction: (DocumentEntity, ItemAction) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding(),
    ) {
        LibraryTopBar(
            title = state?.folder?.name ?: stringResource(R.string.library_title),
            path = if (isRoot) null else state?.path.orEmpty(),
            onBack = if (isRoot) null else onBack,
            onNewFolder = onNewFolder,
            onNewNotebook = onNewNotebook,
            onImportPdf = onImportPdf,
        )
        if (isImporting) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Outline)
        } else {
            Spacer(Modifier.height(4.dp))
        }

        if (state == null) return@Column
        if (state.folders.isEmpty() && state.documents.isEmpty()) {
            EmptyLibrary(isRoot)
            return@Column
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 168.dp),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.folders.isNotEmpty()) {
                item(key = "folders-header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                    SectionHeader(stringResource(R.string.section_folders))
                }
                items(state.folders, key = { "f${it.folder.id}" }, contentType = { "folder" }) { item ->
                    FolderCard(
                        item = item,
                        onOpen = { onOpenFolder(item.folder.id) },
                        onAction = { onFolderAction(item.folder, it) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (state.documents.isNotEmpty()) {
                item(key = "documents-header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                    SectionHeader(stringResource(R.string.section_documents))
                }
                items(state.documents, key = { "d${it.id}" }, contentType = { "document" }) { document ->
                    DocumentCard(
                        document = document,
                        onOpen = { onOpenDocument(document.id) },
                        onAction = { onDocumentAction(document, it) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryTopBar(
    title: String,
    path: List<FolderEntity>?,
    onBack: (() -> Unit)?,
    onNewFolder: () -> Unit,
    onNewNotebook: () -> Unit,
    onImportPdf: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = TextPrimary)
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            if (path != null) {
                val names = listOf(stringResource(R.string.library_title)) + path.map { it.name }
                Text(
                    text = names.joinToString("  ›  "),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            TopAction(Icons.Filled.CreateNewFolder, stringResource(R.string.action_new_folder), onNewFolder)
            TopAction(Icons.Filled.NoteAdd, stringResource(R.string.action_new_notebook), onNewNotebook)
            TopAction(Icons.Filled.PictureAsPdf, stringResource(R.string.action_import_pdf), onImportPdf, highlighted = true)
        }
    }
}

@Composable
private fun TopAction(icon: ImageVector, label: String, onClick: () -> Unit, highlighted: Boolean = false) {
    TextButton(onClick = onClick) {
        Icon(icon, contentDescription = null, tint = if (highlighted) Accent else TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (highlighted) Accent else TextPrimary, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = TextMuted,
        modifier = Modifier.padding(start = 2.dp, top = 8.dp),
    )
}

@Composable
private fun EmptyLibrary(isRoot: Boolean) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(if (isRoot) R.string.library_empty else R.string.folder_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(32.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCard(
    item: FolderItem,
    onOpen: () -> Unit,
    onAction: (ItemAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(SurfaceCard)
                .border(1.dp, Outline, shape)
                .combinedClickable(onClick = onOpen, onLongClick = { menuOpen = true })
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Folder, contentDescription = null, tint = Accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.folder.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(R.plurals.folder_items, item.itemCount, item.itemCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more), tint = TextMuted)
            }
        }
        ItemMenu(expanded = menuOpen, onDismiss = { menuOpen = false }, onAction = onAction)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentCard(
    document: DocumentEntity,
    onOpen: () -> Unit,
    onAction: (ItemAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val cache = appContainer().thumbnailCache
    val thumbnail by produceState<ImageBitmap?>(
        initialValue = cache.cached(document.id, document.updatedAt),
        document.id,
        document.updatedAt,
    ) {
        // load() devuelve la miniatura del caché si ya estaba, así que no vuelve a leer el archivo.
        value = cache.load(document.id, document.updatedAt)
    }

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .combinedClickable(onClick = onOpen, onLongClick = { menuOpen = true }),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(PAGE_ASPECT)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .border(1.dp, Outline, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val image = thumbnail
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (document.kind == DocumentKind.PDF) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(40.dp))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 2.dp, top = 8.dp),
                ) {
                    Text(
                        document.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = documentSubtitle(document),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more), tint = TextMuted)
                }
            }
        }
        ItemMenu(expanded = menuOpen, onDismiss = { menuOpen = false }, onAction = onAction)
    }
}

@Composable
private fun documentSubtitle(document: DocumentEntity): String {
    val kind = stringResource(if (document.kind == DocumentKind.PDF) R.string.kind_pdf else R.string.kind_notebook)
    val pages = pluralStringResource(R.plurals.page_count, document.pageCount, document.pageCount)
    val edited = DateUtils.getRelativeTimeSpanString(document.updatedAt).toString()
    return "$kind · $pages · $edited"
}

@Composable
private fun ItemMenu(expanded: Boolean, onDismiss: () -> Unit, onAction: (ItemAction) -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_rename), color = TextPrimary) },
            onClick = { onDismiss(); onAction(ItemAction.RENAME) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_move), color = TextPrimary) },
            onClick = { onDismiss(); onAction(ItemAction.MOVE) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onAction(ItemAction.DELETE) },
        )
    }
}

/** Proporción de una hoja carta (ancho / alto). */
private const val PAGE_ASPECT = 612f / 792f
