# PDFs y figuras

## Importar

1. Se copia el PDF a `files/pdfs/` (el original puede moverse o borrarse sin afectar al documento).
2. Se abre con `PdfRenderer` para contar las páginas y leer su tamaño. Si no abre (dañado o con
   contraseña) se descarta y se avisa.
3. En una transacción se crea el documento y una página por cada página del PDF.
4. Se dibuja la miniatura de la primera página.

Lo mismo ocurre al abrir un PDF desde otra app con "Abrir con": se importa en la raíz de la biblioteca y
se abre en el editor.

## Coordenadas

Todo se guarda en puntos PDF (1/72 de pulgada), con el origen arriba a la izquierda de la página tal como
se ve. Las páginas de los cuadernos son tamaño carta (612 × 792 pt).

Un PDF usa el origen abajo a la izquierda, puede tener un CropBox desplazado y puede estar rotado con
`/Rotate`. `PdfCoordinates` calcula la matriz que lleva un punto visible (u, v) al espacio del PDF:

| Rotación | x | y |
|:---:|:---|:---|
| 0° | izquierda + u | arriba − v |
| 90° | izquierda + v | abajo + u |
| 180° | derecha − u | abajo + v |
| 270° | derecha − v | arriba − u |

Al exportar, esa matriz se aplica con el operador `cm` y la tinta se escribe con las mismas coordenadas
que en pantalla. Las cuatro rotaciones tienen pruebas unitarias.

## Exportar

- Las páginas del PDF original se copian tal cual con PdfBox: el texto sigue siendo texto y se puede
  seleccionar o buscar.
- La tinta se agrega encima como vectores: la pluma como contornos rellenos, el marcador como trazos
  con transparencia y modo *multiply*, y las figuras como líneas con sus etiquetas en Helvetica.
- Las páginas en blanco se crean con su plantilla.
- PdfBox usa hasta 64 MB de memoria y el resto en archivos temporales, para que un PDF grande no agote
  la memoria.

"Exportar PDF" guarda donde el usuario elija; "Compartir PDF" lo deja en la caché y abre el menú de
compartir de Android.

## Geometría de los trazos

La pluma es un contorno relleno de ancho variable:

1. El ancho de cada punto es `grosor × (0.35 + 0.65 · presión^0.6)`, suavizado exponencialmente para que
   el borde no tiemble.
2. Cada punto se desplaza a la izquierda y a la derecha por la mitad de su ancho, siguiendo la normal de
   la dirección entre sus vecinos.
3. Los dos bordes se suavizan con curvas cuadráticas que pasan por los puntos medios.
4. Los extremos se cierran con semicírculos (arcos de Bézier cúbicas).

El resultado es una sola figura rellena por trazo: lo más barato de dibujar en la GPU y de escribir en
un PDF. El marcador es la línea central suavizada con trazo redondo de ancho constante.

## Planos cartesianos

- **Plano cartesiano**: origen al centro, ejes con flecha en ambos extremos.
- **Primer cuadrante**: origen abajo a la izquierda con un margen de 14 pt para los números.

Las marcas están cada 5 mm (14.17 pt), la misma separación que la hoja cuadriculada, y al insertar un
plano su origen se ajusta a esa cuadrícula para que los ejes coincidan con las líneas de la hoja. La
cuadrícula del plano (tenue) y la numeración con los nombres de los ejes son opcionales. Al escalar un
plano, las marcas mantienen su separación y aparecen más o menos números.

Las líneas y flechas se enderezan si quedan a menos de 4° de la horizontal o la vertical.
