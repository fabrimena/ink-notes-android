package com.fabrimena.inknotes

import android.content.Context
import com.fabrimena.inknotes.data.files.FileLayout
import com.fabrimena.inknotes.data.files.InkStore
import com.fabrimena.inknotes.data.files.ThumbnailRenderer
import com.fabrimena.inknotes.data.local.AppDatabase
import com.fabrimena.inknotes.data.repository.DocumentRepository
import com.fabrimena.inknotes.data.repository.LibraryRepository
import com.fabrimena.inknotes.data.settings.ToolSettingsStore
import com.fabrimena.inknotes.export.PdfExporter
import com.fabrimena.inknotes.ui.library.ThumbnailCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Inyección de dependencias manual. Para una app de este tamaño evita el costo de arranque
 * y la complejidad de un framework como Hilt. Todo se crea la primera vez que se usa.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    /**
     * Ámbito que vive lo mismo que el proceso. Se usa para guardar al salir del editor,
     * cuando el ámbito del ViewModel ya fue cancelado.
     */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database: AppDatabase by lazy { AppDatabase.build(appContext) }

    val files: FileLayout by lazy { FileLayout(appContext) }

    private val inkStore: InkStore by lazy { InkStore(files) }

    val thumbnails: ThumbnailRenderer by lazy { ThumbnailRenderer(files) }

    val thumbnailCache: ThumbnailCache by lazy { ThumbnailCache(files) }

    val libraryRepository: LibraryRepository by lazy {
        LibraryRepository(database, files, thumbnails, appContext.contentResolver)
    }

    val documentRepository: DocumentRepository by lazy { DocumentRepository(database, files, inkStore) }

    val toolSettings: ToolSettingsStore by lazy { ToolSettingsStore(appContext) }

    val pdfExporter: PdfExporter by lazy { PdfExporter(appContext) }
}
