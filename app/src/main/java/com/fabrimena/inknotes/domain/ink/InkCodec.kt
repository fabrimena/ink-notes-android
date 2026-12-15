package com.fabrimena.inknotes.domain.ink

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Formato binario de la tinta de una página. Es compacto y se lee sin analizar texto, así que abrir un
 * cuaderno con miles de trazos toma pocos milisegundos.
 *
 * ```
 * int   magic  "INK1"
 * int   versión
 * int   número de elementos
 * por elemento:
 *   byte tipo (1 = trazo, 2 = figura)
 *   trazo:  long id, byte herramienta, int color, float grosor, int puntos, float[3·puntos] (x, y, presión)
 *   figura: long id, byte tipo, int color, float grosor, float x1, y1, x2, y2, int banderas
 * ```
 *
 * Todo va en little endian. Los códigos de herramienta y figura son fijos (ver [InkTool] y [ShapeKind]).
 */
object InkCodec {

    private const val MAGIC = 0x494E4B31
    private const val VERSION = 1
    private const val TYPE_STROKE: Byte = 1
    private const val TYPE_SHAPE: Byte = 2

    private const val HEADER_BYTES = 12
    private const val STROKE_FIXED_BYTES = 1 + 8 + 1 + 4 + 4 + 4
    private const val SHAPE_BYTES = 1 + 8 + 1 + 4 + 4 + 16 + 4

    fun encode(items: List<InkItem>): ByteArray {
        var size = HEADER_BYTES
        for (item in items) {
            size += when (item) {
                is Stroke -> STROKE_FIXED_BYTES + item.points.size * 4
                is Shape -> SHAPE_BYTES
            }
        }
        val buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(MAGIC)
        buffer.putInt(VERSION)
        buffer.putInt(items.size)
        for (item in items) {
            when (item) {
                is Stroke -> {
                    buffer.put(TYPE_STROKE)
                    buffer.putLong(item.id)
                    buffer.put(item.tool.code.toByte())
                    buffer.putInt(item.color)
                    buffer.putFloat(item.width)
                    buffer.putInt(item.pointCount)
                    buffer.asFloatBuffer().put(item.points, 0, item.pointCount * Stroke.POINT_STRIDE)
                    buffer.position(buffer.position() + item.pointCount * Stroke.POINT_STRIDE * 4)
                }

                is Shape -> {
                    buffer.put(TYPE_SHAPE)
                    buffer.putLong(item.id)
                    buffer.put(item.kind.code.toByte())
                    buffer.putInt(item.color)
                    buffer.putFloat(item.width)
                    buffer.putFloat(item.x1)
                    buffer.putFloat(item.y1)
                    buffer.putFloat(item.x2)
                    buffer.putFloat(item.y2)
                    buffer.putInt(item.flags)
                }
            }
        }
        return buffer.array()
    }

    /**
     * Lee los elementos de [bytes]. Si el archivo está dañado devuelve los elementos que se pudieron
     * leer hasta el error, en lugar de perder toda la página.
     */
    fun decode(bytes: ByteArray): List<InkItem> {
        if (bytes.size < HEADER_BYTES) return emptyList()
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buffer.getInt() != MAGIC) return emptyList()
        val version = buffer.getInt()
        if (version > VERSION) return emptyList()
        val count = buffer.getInt()
        if (count < 0) return emptyList()
        val items = ArrayList<InkItem>(minOf(count, 4096))
        try {
            repeat(count) {
                when (buffer.get()) {
                    TYPE_STROKE -> {
                        val id = buffer.getLong()
                        val tool = InkTool.fromCode(buffer.get().toInt())
                        val color = buffer.getInt()
                        val width = buffer.getFloat()
                        val points = buffer.getInt()
                        val floats = points * Stroke.POINT_STRIDE
                        if (points <= 0 || floats * 4 > buffer.remaining()) return items
                        val data = FloatArray(floats)
                        buffer.asFloatBuffer().get(data)
                        buffer.position(buffer.position() + floats * 4)
                        items += Stroke(id, tool, color, width, data)
                    }

                    TYPE_SHAPE -> items += Shape(
                        id = buffer.getLong(),
                        kind = ShapeKind.fromCode(buffer.get().toInt()),
                        color = buffer.getInt(),
                        width = buffer.getFloat(),
                        x1 = buffer.getFloat(),
                        y1 = buffer.getFloat(),
                        x2 = buffer.getFloat(),
                        y2 = buffer.getFloat(),
                        flags = buffer.getInt(),
                    )

                    else -> return items
                }
            }
        } catch (_: BufferUnderflowException) {
            return items
        }
        return items
    }
}
