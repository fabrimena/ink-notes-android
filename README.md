# Ink Notes

[![CI](https://github.com/fabrimena/ink-notes-android/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/fabrimena/ink-notes-android/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/fabrimena/ink-notes-android)](https://github.com/fabrimena/ink-notes-android/releases/latest)

App de notas a mano para tablets Android con lápiz. Organiza cuadernos y PDFs en carpetas, permite
escribir y resaltar sobre los PDFs, e insertar figuras como planos cartesianos. Es nativa (Kotlin y
Jetpack Compose), funciona sin conexión y está optimizada para que la tinta aparezca pegada a la punta
del lápiz.

## Propósito

La app se desarrolló para cubrir requisitos que no cumplía la app de notas que trae la tablet. Los
requisitos fueron:

- Que escribir con el lápiz sea rápido y responda sin retraso, por encima de cualquier otra cosa.
- Abrir PDFs y escribir o resaltar sobre ellos.
- Carpetas, y dentro de ellas cuadernos y PDFs.
- Insertar figuras, entre ellas planos con ejes coordenados.
- Colores a elegir para la pluma y el marcador.

## Funcionalidades

- **Biblioteca**
  - Carpetas anidadas con cuadernos y PDFs; renombrar, mover y eliminar.
  - Miniatura de la primera página de cada documento.
  - Importar PDFs desde el selector de archivos o con "Abrir con" desde otra app.
- **Cuadernos**: páginas tamaño carta en blanco, rayadas, cuadriculadas (5 mm) o punteadas; agregar y
  eliminar páginas.
- **PDFs**: cada página del PDF es el fondo de una página del documento. Se puede escribir, resaltar e
  insertar páginas en blanco entre ellas. Al exportar, el PDF original se conserva (el texto sigue siendo
  seleccionable) y la tinta se agrega como vectores.
- **Herramientas**
  - Pluma con presión del lápiz, tres grosores y colores rápidos más una paleta completa.
  - Marcador translúcido que se mezcla con el fondo (el texto debajo sigue negro), con su propia paleta.
  - Borrador de trazos, con tres tamaños. El botón lateral del lápiz o su punta de borrador borran sin
    cambiar de herramienta.
  - Selección con lazo para mover, escalar, duplicar o eliminar.
  - Figuras: línea, flecha, rectángulo, elipse, triángulo, plano cartesiano y primer cuadrante, con
    cuadrícula y numeración opcionales. El origen de los planos cae sobre la cuadrícula de la hoja.
- **Gestos**: un dedo desplaza, dos dedos hacen zoom, tocar con dos dedos deshace y con tres rehace. La
  palma se ignora mientras el lápiz está en la pantalla.
- **Exportar y compartir** cualquier documento como PDF.

## Instalación

1. Desde la tablet, abre la sección [Releases](https://github.com/fabrimena/ink-notes-android/releases/latest)
   y descarga `ink-notes-vX.Y.Z.apk`.
2. Abre el archivo. La primera vez Android pide permitir la instalación de apps desde el navegador o el
   gestor de archivos.
3. Para actualizar, instala el APK de la versión nueva encima de la anterior: los documentos se conservan
   porque todas las versiones se firman con la misma llave.

Requiere Android 10 (API 29) o posterior.

## Tecnologías

| Área | Elección |
|:---|:---|
| Lenguaje | Kotlin 2.0 |
| Interfaz | Jetpack Compose con Material 3; el lienzo es una `View` propia con `RenderNode` |
| Persistencia | Room (SQLite) para la biblioteca y archivos binarios por página para la tinta |
| PDF | `PdfRenderer` de Android para mostrar y PdfBox-Android para exportar |
| Arquitectura | MVVM con repositorios y dependencias manuales |
| Build | Gradle 8.11 con version catalog, R8 y reducción de recursos en release |
| CI/CD | GitHub Actions: lint, pruebas y APK de debug en cada push; APK firmado en cada release |

## Estructura del repositorio

```
.
├── app/
│   └── src/
│       ├── main/java/com/fabrimena/inknotes/
│       │   ├── data/              Room, archivos (tinta, PDFs, miniaturas), ajustes y repositorios
│       │   ├── domain/            Modelo de tinta, geometría, historial y formato binario (Kotlin puro)
│       │   ├── export/            Exportación a PDF
│       │   ├── ink/               Dibujo de la tinta sobre un Canvas de Android
│       │   └── ui/                Tema, componentes, navegación, biblioteca, editor y lienzo
│       └── test/                  Pruebas unitarias del dominio
├── docs/                          Documentación técnica
├── signing/                       Llave de firma de release, cifrada
├── .github/workflows/             CI y publicación de releases
└── gradle/libs.versions.toml      Versiones de todas las dependencias
```

## Compilar localmente

Requisitos: JDK 17 y el Android SDK (o Android Studio).

```bash
./gradlew testDebugUnitTest   # pruebas unitarias
./gradlew assembleDebug       # APK de debug en app/build/outputs/apk/debug/
./gradlew installDebug        # instala en un dispositivo conectado por USB
```

El build de debug usa el sufijo `.debug` en el ID de la app, así que puede convivir con la versión
instalada desde Releases.

## Documentación

El índice está en [docs/README.md](docs/README.md): arquitectura, el lienzo y la latencia del lápiz,
PDFs y figuras, y el flujo de trabajo (ramas, commits, CI y releases).

## Licencia

[MIT](LICENSE)
