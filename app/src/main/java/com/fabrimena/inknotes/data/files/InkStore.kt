package com.fabrimena.inknotes.data.files

import com.fabrimena.inknotes.domain.ink.InkCodec
import com.fabrimena.inknotes.domain.ink.InkItem
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Lectura y escritura de la tinta de cada página. Las funciones bloquean: se llaman en Dispatchers.IO. */
class InkStore(private val files: FileLayout) {

    fun read(documentId: Long, pageId: Long): List<InkItem> {
        val file = files.inkFile(documentId, pageId)
        if (!file.exists()) return emptyList()
        return try {
            InkCodec.decode(file.readBytes())
        } catch (_: IOException) {
            emptyList()
        }
    }

    /**
     * Escribe de forma atómica: primero a un archivo temporal y luego lo renombra. Si la app se cierra a
     * mitad de la escritura, la versión anterior queda intacta. Una página sin tinta no ocupa archivo.
     */
    fun write(documentId: Long, pageId: Long, items: List<InkItem>) {
        val file = files.inkFile(documentId, pageId)
        if (items.isEmpty()) {
            file.delete()
            return
        }
        val dir = file.parentFile ?: return
        dir.mkdirs()
        val temp = File(dir, "${file.name}.tmp")
        FileOutputStream(temp).use { out ->
            out.write(InkCodec.encode(items))
            out.fd.sync()
        }
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
    }

    fun delete(documentId: Long, pageId: Long) {
        files.inkFile(documentId, pageId).delete()
    }
}
