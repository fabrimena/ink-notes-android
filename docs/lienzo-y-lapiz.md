# Lienzo y lápiz

El requisito principal de la app es que escribir se sienta inmediato. Este documento explica de dónde
viene la latencia entre la punta del lápiz y la tinta en pantalla y qué hace `InkCanvasView` para
reducirla.

## De dónde viene el retraso

```
lápiz ──► digitalizador ──► Android agrupa ──► la app procesa ──► GPU dibuja ──► pantalla muestra
           (fijo)            eventos por cuadro   y pide un cuadro    el cuadro      el cuadro
```

Una app típica pierde de dos a tres cuadros: Android entrega los eventos del lápiz agrupados una vez por
cuadro, la app dibuja en el cuadro siguiente y la pantalla lo muestra en el otro. A 60 Hz eso son más de
30 ms, suficiente para ver la tinta "persiguiendo" la punta.

## Qué hace la app

| Técnica | Efecto |
|:---|:---|
| Frecuencia de refresco máxima | `MainActivity` pide el modo de pantalla con más Hz (120 Hz en pantallas que lo soportan). Cada cuadro dura la mitad que a 60 Hz. |
| `requestUnbufferedDispatch` | Al tocar con el lápiz, Android entrega cada muestra apenas llega en lugar de agruparlas por cuadro. |
| Muestras históricas | Cada `MotionEvent` trae los puntos intermedios; se usan todos, así el trazo no se ve poligonal con movimientos rápidos. |
| Predicción | `StrokePredictor` extrapola la velocidad de los últimos ~8 ms y dibuja un tramo corto (máx. 18 dp) por delante del último punto real. Se reemplaza en cada cuadro y nunca se guarda. |
| Trazo en tramos | El trazo en curso se congela cada 64 puntos en un `Path` que ya no cambia. Por cuadro solo se reconstruye el último tramo, así un trazo largo cuesta lo mismo que uno corto. |
| `RenderNode` por página | La tinta terminada se graba una vez en una lista de dibujo de la GPU. Desplazarse, hacer zoom o dibujar encima solo la reproduce, sin recorrer los trazos. |
| Geometría en caché | El contorno de cada trazo se calcula una vez; al grabar de nuevo una página se reutilizan los de los trazos que no cambiaron. |
| PDF en otro hilo | El PDF se dibuja en un hilo propio de menor prioridad y nunca bloquea el hilo principal ni el lápiz. |

Al levantar el lápiz, el trazo pasa del tramo en vivo al `RenderNode` de la página en el mismo cuadro,
así que no hay parpadeo.

## Cómo se dibuja una página

```
fondo blanco
└─ PDF: bitmap base (página completa al ancho de pantalla)
   └─ mosaico de detalle (solo con zoom: la parte visible a resolución exacta)
plantilla (renglones, cuadrícula o puntos)            ┐
marcador (multiplica con el fondo)                    ├─ RenderNode de la página
pluma y figuras                                       ┘
trazo en curso, vista previa de la figura y selección
```

El marcador se dibuja antes que la pluma y con el modo de mezcla *multiply*: resalta sin opacar el texto
del PDF ni la tinta, como un resaltador real.

Las páginas se acomodan una debajo de otra. El zoom va de 0.35× a 6× respecto al ancho de la página;
con más de 1.15× se pide un mosaico del PDF a resolución exacta cuando la vista se queda quieta 140 ms.
Las listas de dibujo de las páginas lejanas se liberan para no acumular memoria en documentos largos.

## Gestos

| Entrada | Acción |
|:---|:---|
| Lápiz | La herramienta activa (pluma, marcador, borrador, selección o figura). |
| Punta de borrador o botón lateral del lápiz | Borra mientras se mantiene, sin cambiar de herramienta. |
| Un dedo | Desplaza, con inercia. |
| Dos dedos | Zoom y desplazamiento a la vez, centrados entre los dedos. |
| Toque con dos dedos | Deshacer. |
| Toque con tres dedos | Rehacer. |

Mientras el lápiz está en la pantalla los dedos se ignoran, así la palma no raya ni mueve la página. Si
se activa "Dibujar con el dedo", un dedo dibuja; si llega un segundo dedo en los primeros 220 ms, el trazo
se descarta y el gesto pasa a ser zoom. En Android 13 o posterior, un toque que el sistema marca como palma
(`FLAG_CANCELED`) se descarta.

## Selección y figuras

- El lazo selecciona los elementos que tienen al menos el 60 % de sus puntos dentro. Un toque sin
  arrastrar selecciona el elemento de más arriba bajo el lápiz (en las figuras, también su interior).
- La selección se arrastra para moverla y se escala desde el asa de la esquina. Mientras se mueve, la
  página se graba sin los elementos seleccionados y estos se dibujan aparte con la transformación.
- Una figura nueva queda seleccionada para ajustarla de inmediato. Un toque sin arrastrar la inserta con
  un tamaño predeterminado.
