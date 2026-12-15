package com.fabrimena.inknotes.domain.ink

/** Fondo de una página en blanco. Room lo guarda como texto con el nombre de la constante. */
enum class PageTemplate {
    BLANK,
    LINED,
    GRID,
    DOTS,
}

/** Líneas y puntos de las plantillas, en unidades de página. */
object TemplateGeometry {

    /** Renglones de ~7.8 mm. */
    const val LINE_SPACING = 22f

    /** Espacio sobre el primer renglón. */
    const val LINED_TOP = 64f

    /** Posición de la línea de margen de las hojas rayadas. */
    const val MARGIN_X = 56f

    /** Cuadrícula de 5 mm, la misma separación que las marcas de los planos cartesianos. */
    const val GRID_SPACING = ShapeGeometry.AXIS_SPACING

    /** Segmentos (x0, y0, x1, y1, …) de los renglones o de la cuadrícula. Vacío si no tiene líneas. */
    fun lines(template: PageTemplate, width: Float, height: Float): FloatArray = when (template) {
        PageTemplate.LINED -> {
            val rows = ((height - LINED_TOP) / LINE_SPACING).toInt().coerceAtLeast(0)
            FloatArray(rows * 4).also { out ->
                for (i in 0 until rows) {
                    val y = LINED_TOP + LINE_SPACING * (i + 1)
                    out[i * 4] = 0f
                    out[i * 4 + 1] = y
                    out[i * 4 + 2] = width
                    out[i * 4 + 3] = y
                }
            }
        }

        PageTemplate.GRID -> {
            val columns = (width / GRID_SPACING).toInt()
            val rows = (height / GRID_SPACING).toInt()
            val out = FloatArray((columns + rows) * 4)
            var k = 0
            for (c in 1..columns) {
                val x = c * GRID_SPACING
                if (x >= width) break
                out[k++] = x
                out[k++] = 0f
                out[k++] = x
                out[k++] = height
            }
            for (r in 1..rows) {
                val y = r * GRID_SPACING
                if (y >= height) break
                out[k++] = 0f
                out[k++] = y
                out[k++] = width
                out[k++] = y
            }
            out.copyOf(k)
        }

        PageTemplate.BLANK, PageTemplate.DOTS -> FloatArray(0)
    }

    /** Línea vertical del margen de las hojas rayadas, o `null`. */
    fun marginLine(template: PageTemplate, height: Float): FloatArray? =
        if (template == PageTemplate.LINED) floatArrayOf(MARGIN_X, 0f, MARGIN_X, height) else null

    /** Puntos (x, y) de la plantilla punteada. */
    fun dots(template: PageTemplate, width: Float, height: Float): FloatArray {
        if (template != PageTemplate.DOTS) return FloatArray(0)
        val columns = ((width / GRID_SPACING).toInt() - 1).coerceAtLeast(0)
        val rows = ((height / GRID_SPACING).toInt() - 1).coerceAtLeast(0)
        val out = FloatArray(columns * rows * 2)
        var k = 0
        for (r in 1..rows) {
            for (c in 1..columns) {
                out[k++] = c * GRID_SPACING
                out[k++] = r * GRID_SPACING
            }
        }
        return out
    }
}
