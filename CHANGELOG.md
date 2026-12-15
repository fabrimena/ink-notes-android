# Changelog

Todos los cambios relevantes del proyecto se registran en este archivo.

El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y el proyecto usa
[versionado semántico](https://semver.org/lang/es/).

## [Sin publicar]

## [1.0.0] - 2026-12-15

### Agregado

- Biblioteca con carpetas anidadas, cuadernos y PDFs; renombrar, mover y eliminar, con miniaturas.
- Cuadernos con páginas tamaño carta en blanco, rayadas, cuadriculadas o punteadas.
- Importación de PDFs desde el selector de archivos y con "Abrir con" desde otras apps.
- Escritura y resaltado sobre las páginas de los PDFs, e inserción de páginas en blanco entre ellas.
- Lienzo de baja latencia: eventos del lápiz sin búfer, predicción del trazo, tramos congelados,
  `RenderNode` por página y frecuencia de refresco máxima.
- Pluma con presión, tres grosores, colores rápidos y paleta completa.
- Marcador translúcido con mezcla *multiply* y paleta propia.
- Borrador de trazos con tres tamaños, también con la punta de borrador o el botón lateral del lápiz.
- Selección con lazo para mover, escalar, duplicar y eliminar.
- Figuras: línea, flecha, rectángulo, elipse, triángulo, plano cartesiano y primer cuadrante, con
  cuadrícula y numeración opcionales.
- Deshacer y rehacer, también con toques de dos y tres dedos.
- Zoom y desplazamiento con los dedos, con la palma ignorada mientras se escribe.
- Exportar y compartir documentos como PDF, conservando el PDF original y agregando la tinta como vectores.
- Integración continua con lint, pruebas unitarias y APK de debug.
- Compilación automática del APK firmado al publicar un release, que queda adjunto al release.

[Sin publicar]: https://github.com/fabrimena/ink-notes-android/compare/v1.0.0...HEAD
[1.0.0]: https://github.com/fabrimena/ink-notes-android/releases/tag/v1.0.0
