# Arquitectura

La app sigue MVVM. Cada pantalla tiene un ViewModel, los ViewModels hablan con repositorios y solo los
repositorios tocan Room y los archivos. El lienzo del editor es la excepción a "todo en Compose": es una
`View` propia por rendimiento (ver [lienzo-y-lapiz.md](lienzo-y-lapiz.md)).

```
 ui/ (Compose)                 ViewModel                 data/repository           data/
┌──────────────────┐  estado  ┌──────────────────┐ suspend ┌──────────────────┐   ┌───────────────────┐
│ LibraryScreen    │◄─────────│ LibraryViewModel │────────►│ LibraryRepository│──►│ Room: folders,    │
│                  │  eventos │                  │◄────────│                  │   │ documents, pages  │
├──────────────────┤          ├──────────────────┤  Flow   ├──────────────────┤   ├───────────────────┤
│ EditorScreen     │◄─────────│ EditorViewModel  │────────►│ DocumentRepository──►│ files/ink/*.ink   │
│  └ InkCanvasView │─────────►│  └ InkDocument   │         │                  │   │ files/pdfs/*.pdf  │
└──────────────────┘          └────────┬─────────┘         └──────────────────┘   │ files/thumbs/*.png│
                                       │                                          └───────────────────┘
                                       ▼
                              domain/ (Kotlin puro)
                              trazos, figuras, geometría, historial, formato binario
```

## Capas

| Capa | Paquete | Responsabilidad |
|:---|:---|:---|
| Interfaz | `ui/` | Composables sin lógica de negocio y el lienzo (`ui/canvas`). |
| Estado | `ui/*/…ViewModel` | Estado de cada pantalla y sus acciones. |
| Dominio | `domain/` | Modelo de tinta, geometría, pruebas de contacto, historial y formato de archivo. No depende de Android y se prueba con JUnit. |
| Dibujo | `ink/` | Traduce la geometría del dominio a `Path` y `Canvas` de Android. |
| Datos | `data/` | Room, archivos, ajustes y los repositorios que los agrupan. |
| Exportación | `export/` | Escribe el documento como PDF con PdfBox. |

Las dependencias se crean a mano en `AppContainer`, que vive en la clase `Application`, y todas son
perezosas: abrir la biblioteca no carga PdfBox ni el renderer de PDF.

## Modelo de datos

```
folders                      documents                         pages
┌─────────────┬─────────┐    ┌──────────────────┬─────────┐    ┌────────────────┬─────────┐
│ id (PK)     │ INTEGER │◄─┐ │ id (PK)          │ INTEGER │◄───│ document_id    │ INTEGER │
│ parent_id   │ INTEGER │──┘ │ folder_id        │ INTEGER │    │ id (PK)        │ INTEGER │
│ name        │ TEXT    │◄───│ kind             │ TEXT    │    │ position       │ INTEGER │
│ created_at  │ INTEGER │    │ title            │ TEXT    │    │ pdf_page_index │ INTEGER │
│ updated_at  │ INTEGER │    │ page_count       │ INTEGER │    │ template       │ TEXT    │
└─────────────┴─────────┘    │ default_template │ TEXT    │    │ width, height  │ REAL    │
                             │ created_at       │ INTEGER │    └────────────────┴─────────┘
                             │ updated_at       │ INTEGER │
                             └──────────────────┴─────────┘
```

- `parent_id` y `folder_id` son `NULL` en la raíz de la biblioteca.
- `kind` distingue cuaderno (`NOTEBOOK`) y PDF (`PDF`). Un PDF guarda una copia del archivo, así que
  sigue abriendo aunque el original se mueva o se borre.
- Cada página dice qué página del PDF dibuja de fondo (`pdf_page_index`) o, si es `NULL`, qué plantilla
  usa. Así un PDF puede tener páginas en blanco intercaladas.
- Borrar una carpeta borra en una transacción sus subcarpetas, documentos y páginas, y después sus archivos.

## Tinta

La tinta no vive en la base de datos: cada página tiene un archivo `files/ink/<documento>/<página>.ink`
con el formato binario de `InkCodec` (trazos como tríos x, y, presión en `float`, y figuras con sus dos
esquinas). Una fila de SQLite en Android no puede pasar de 2 MB y una página muy escrita puede llegar a
eso; además, leer un arreglo de `float` es mucho más rápido que reconstruir filas.

Los elementos son inmutables. Mover, escalar o deshacer crea elementos nuevos, de modo que los cachés de
dibujo usan la identidad del objeto como llave y nunca quedan desactualizados.

## Edición y guardado

1. `EditorViewModel` lee el documento, sus páginas y toda su tinta, y arma un `InkDocument` en memoria.
2. Todo cambio pasa por `InkDocument` (agregar, quitar, reemplazar), que registra el cambio para
   deshacer/rehacer y avisa qué página cambió.
3. El lienzo vuelve a grabar solo esa página; el ViewModel la marca como pendiente.
4. Tras 1.2 s sin cambios, al pasar a segundo plano o al salir, se copian las páginas pendientes en el hilo
   principal y se escriben en el ámbito de la aplicación, en orden (con un `Mutex`) y de forma atómica
   (archivo temporal y `rename`).
5. Al salir, si la tinta cambió, se vuelve a dibujar la miniatura de la primera página.

El historial guarda hasta 200 cambios por documento. Un gesto del borrador se registra como un solo
cambio aunque haya borrado muchos trazos en varias páginas.

## Respaldo

La base de datos y `files/ink/` entran en el respaldo automático de Android. Los PDFs no, porque pueden
pasar del límite de 25 MB; sí se copian en la transferencia directa entre dispositivos. Si se restaura un
documento PDF sin su archivo, el editor muestra sus páginas con el aviso "PDF no disponible" y la tinta
se conserva.
