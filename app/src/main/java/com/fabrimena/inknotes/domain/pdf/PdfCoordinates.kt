package com.fabrimena.inknotes.domain.pdf

import kotlin.math.roundToInt

/**
 * Conversión entre las coordenadas de la app y las de un PDF.
 *
 * La app trabaja con la página tal como se ve (después de aplicar /Rotate), con el origen arriba a la
 * izquierda y el eje y hacia abajo, igual que `PdfRenderer`. El PDF usa la página sin rotar, con el
 * origen abajo a la izquierda (desplazado por el CropBox) y el eje y hacia arriba.
 */
object PdfCoordinates {

    /** Normaliza /Rotate a 0, 90, 180 o 270. */
    fun normalizeRotation(rotation: Int): Int {
        val r = ((rotation % 360) + 360) % 360
        return ((r / 90f).roundToInt() * 90) % 360
    }

    /** Tamaño visible (ancho, alto) de una página con su rotación. */
    fun displaySize(rotation: Int, cropWidth: Float, cropHeight: Float): Pair<Float, Float> =
        if (normalizeRotation(rotation) % 180 == 90) cropHeight to cropWidth else cropWidth to cropHeight

    /**
     * Matriz PDF [a, b, c, d, e, f] que lleva un punto visible (u, v) a coordenadas PDF:
     * x = a·u + c·v + e, y = b·u + d·v + f.
     *
     * Se aplica con el operador `cm` antes de dibujar, así la tinta se emite en las mismas coordenadas
     * que en pantalla y el grosor de las líneas se conserva.
     */
    fun displayToPdfMatrix(rotation: Int, cropLeft: Float, cropBottom: Float, cropRight: Float, cropTop: Float): FloatArray =
        when (normalizeRotation(rotation)) {
            90 -> floatArrayOf(0f, 1f, 1f, 0f, cropLeft, cropBottom)
            180 -> floatArrayOf(-1f, 0f, 0f, 1f, cropRight, cropBottom)
            270 -> floatArrayOf(0f, -1f, -1f, 0f, cropRight, cropTop)
            else -> floatArrayOf(1f, 0f, 0f, -1f, cropLeft, cropTop)
        }

    /** Aplica la matriz a un punto; se usa en las pruebas. */
    fun apply(matrix: FloatArray, u: Float, v: Float): Pair<Float, Float> =
        (matrix[0] * u + matrix[2] * v + matrix[4]) to (matrix[1] * u + matrix[3] * v + matrix[5])
}
