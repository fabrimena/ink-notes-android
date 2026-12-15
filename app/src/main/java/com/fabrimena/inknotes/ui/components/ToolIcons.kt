package com.fabrimena.inknotes.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Íconos de las herramientas de dibujo que no existen en Material Icons. */
object ToolIcons {

    val Pen: ImageVector by lazy {
        icon(
            "Pen",
            "M3,21 L4.2,16.6 L15.6,5.2 L18.8,8.4 L7.4,19.8 Z " +
                "M16.8,4 L18.2,2.6 C18.6,2.2 19.2,2.2 19.6,2.6 L21.4,4.4 C21.8,4.8 21.8,5.4 21.4,5.8 L20,7.2 Z",
        )
    }

    val Highlighter: ImageVector by lazy {
        icon(
            "Highlighter",
            // Cuerpo, punta biselada y la línea resaltada.
            "M15.2,2.6 L21.4,8.8 L13.2,17 L7,10.8 Z " +
                "M6.2,11.8 L12.2,17.8 L9.6,20.4 L4.6,20.4 L3.6,19.4 L3.6,14.4 Z " +
                "M13.5,20.2 L21.5,20.2 L21.5,22 L13.5,22 Z",
        )
    }

    val Eraser: ImageVector by lazy {
        icon(
            "Eraser",
            "M16.24,3.56 L21.19,8.51 C21.97,9.29 21.97,10.56 21.19,11.34 L12,20.53 " +
                "C10.44,22.09 7.91,22.09 6.34,20.53 L2.81,17 C2.03,16.22 2.03,14.95 2.81,14.17 " +
                "L13.41,3.56 C14.2,2.78 15.46,2.78 16.24,3.56 Z " +
                // Hueco que dibuja la franja del borrador.
                "M4.22,15.58 L7.76,19.11 C8.54,19.9 9.8,19.9 10.59,19.11 L12.12,17.58 L6.46,11.93 Z",
            fillType = PathFillType.EvenOdd,
        )
    }

    private fun icon(name: String, pathData: String, fillType: PathFillType = PathFillType.NonZero): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            pathFillType = fillType,
            fill = SolidColor(Color.Black),
        ).build()
}
