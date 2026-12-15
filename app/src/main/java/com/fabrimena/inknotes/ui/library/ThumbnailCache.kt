package com.fabrimena.inknotes.ui.library

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.fabrimena.inknotes.data.files.FileLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Miniaturas de la biblioteca en memoria. La llave incluye la fecha de modificación del documento,
 * así una miniatura nueva reemplaza a la anterior sin tener que invalidar nada a mano.
 */
class ThumbnailCache(private val files: FileLayout) {

    private val cache = LruCache<String, ImageBitmap>(MAX_ENTRIES)

    fun cached(documentId: Long, version: Long): ImageBitmap? = cache.get(key(documentId, version))

    suspend fun load(documentId: Long, version: Long): ImageBitmap? {
        cached(documentId, version)?.let { return it }
        val bitmap = withContext(Dispatchers.IO) {
            val file = files.thumbnail(documentId)
            if (file.exists()) BitmapFactory.decodeFile(file.path)?.asImageBitmap() else null
        } ?: return null
        cache.put(key(documentId, version), bitmap)
        return bitmap
    }

    private fun key(documentId: Long, version: Long) = "$documentId:$version"

    private companion object {
        const val MAX_ENTRIES = 60
    }
}
