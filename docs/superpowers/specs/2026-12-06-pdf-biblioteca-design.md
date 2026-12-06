# PDF Biblioteca — Diseño

Fecha: 2026-12-06
Estado: borrador para aprobación

## 1. Objetivo

App Android para ver y organizar PDFs. Prioridades, en orden:

1. **Rápida**: arranque, apertura de documentos y cambio entre documentos.
2. **Sencilla**: una pantalla de inicio clara y pocas opciones visibles a la vez.
3. **Biblioteca**: muestra los PDFs nuevos del dispositivo y permite buscar los anteriores.
4. **Herramientas**: zoom, copiar texto, renombrar, mover, copiar y organizar archivos, y quitar, reordenar, rotar, extraer y unir páginas.
5. **App predeterminada**: puede abrir cualquier PDF del sistema.

## 2. Restricciones y decisiones

| Tema | Decisión |
|---|---|
| Compilación | **Local**, con el SDK mínimo de Android (sin Android Studio) en `D:\Android` y Gradle 8.11.1. El repositorio público de GitHub sirve de respaldo y tiene un workflow de Actions listo para cuando la cuenta deje de estar bloqueada por facturación. |
| Plataforma | Nativa: **Kotlin + Jetpack Compose**, `minSdk 33` (Android 13), `targetSdk` y `compileSdk` 35. Las versiones de las herramientas están fijadas en un conjunto ya probado junto (AGP 8.7.3, Kotlin 2.1.0, Gradle 8.11.1); actualizarlas es una tarea aparte. |
| Estilo | **Material You**: colores dinámicos y modo claro u oscuro según el sistema. |
| Nombre | **PDF Biblioteca**. Paquete: `app.pdfbiblioteca`. |
| Acceso a archivos | Todo el teléfono, con el permiso `MANAGE_EXTERNAL_STORAGE` ("Acceso a todos los archivos"). Se instala por fuera de Play Store, así que la política de Play Store no aplica. |
| Firma del APK | Un keystore propio y fijo, guardado en los secretos de GitHub y respaldado en la PC del usuario (`%USERPROFILE%\pdf-biblioteca-firma`). Nunca se guarda en el repositorio, que es público porque GitHub Actions no corre en repositorios privados de esta cuenta. |
| Desarrollo | Opus orquesta, diseña y revisa. Sonnet 5.5 escribe el código, una tarea a la vez. Sin metodología SDD. |

## 3. Arquitectura

Una sola Activity con navegación de Compose. Hay cinco módulos lógicos (paquetes del mismo módulo Gradle) con interfaces claras:

```
app.pdfbiblioteca
├── library/      Índice de PDFs del dispositivo (Room + MediaStore)
├── viewer/       Renderizado y lectura
├── files/        Operaciones de archivo (renombrar, mover, copiar, borrar, compartir)
├── pages/        Edición estructural de páginas (PdfBox-Android)
├── annotations/  Resaltado y notas (PdfBox-Android)
└── ui/           Tema, componentes compartidos, navegación
```

Dependencias permitidas: `ui → {library, viewer, files, pages, annotations}`; `files`, `pages` y `annotations` → `library` (para actualizar el índice). `viewer` no depende de `files` ni de `pages`.

### 3.1 library

- **Fuente**: consulta a `MediaStore.Files` filtrada por `application/pdf`. Es el índice que Android ya mantiene, así que no hay que recorrer el disco a mano y la consulta es rápida.
- **Almacenamiento**: base de datos Room con las tablas:
  - `Document(id, path, name, sizeBytes, modifiedAt, addedAt, pageCount?, lastPage, lastOpenedAt?, favorite, firstSeenAt)`
  - `Collection(id, name)` y `DocumentCollection(documentId, collectionId)` para las carpetas virtuales.
- **Sincronización**: al abrir la app se muestra de inmediato lo que ya está en Room. En segundo plano se compara con MediaStore: se agregan los nuevos, se quitan los borrados y se actualizan los modificados. Un `ContentObserver` detecta cambios mientras la app está abierta.
- **"Nuevos"**: documentos con `firstSeenAt` posterior a la última vez que el usuario vio esa pestaña, o agregados en los últimos 7 días.
- **Búsqueda**: Room con FTS4 sobre el nombre del archivo. Responde mientras se escribe, sin esperas.
- **Miniaturas**: la primera página a baja resolución, generada en segundo plano y guardada en caché de disco (`cacheDir`).

### 3.2 viewer

- **Motor**: `android.graphics.pdf.PdfRenderer` del sistema, que no agrega peso al APK.
- **Lista de páginas**: `LazyColumn` con desplazamiento vertical continuo. Solo se renderizan las páginas visibles y ±2 a cada lado.
- **Caché**: `LruCache` de bitmaps limitado a ~1/4 de la memoria máxima de la app. Con 1/8, una sola página en zoom 3× ya llenaría el caché.
- **Zoom**: pellizco y doble toque. Mientras dura el gesto se escala el bitmap actual; al terminar, se vuelve a renderizar en alta resolución solo la zona visible.
- **Hilo de render**: un único hilo dedicado, porque `PdfRenderer` no es thread-safe. Los trabajos de páginas que ya no están en pantalla se cancelan.
- **Cambio rápido de documento**: el documento anterior queda abierto en memoria (un solo slot) para volver al instante.
- **Modo noche**: un `ColorMatrix` de inversión aplicado al dibujar, sin volver a renderizar.
- **Recordar página**: se guarda `lastPage` en Room al salir y se restaura al abrir.
- **Ir a página**: un diálogo con número de página.
- **Texto (selección, copia y búsqueda)**:
  - Si el dispositivo tiene SDK Extension 13 o superior, se usa la API de texto de `PdfRenderer` (`Page.getTextContents`, `searchText`, `selectContent`), que es nativa y rápida.
  - Si no, se usa PdfBox (`PDFTextStripper`) para buscar y para "copiar el texto de la página". La selección libre con el dedo solo está disponible con la API nativa; esto se documenta en la app.
- **Abrir desde otras apps**: un `intent-filter` para `ACTION_VIEW` con `application/pdf` (esquemas `content` y `file`). Si el URI no es una ruta indexable, el PDF se abre igual; si tiene ruta real, se agrega a la biblioteca.
- **Hacerla predeterminada**: Android no deja que una app se asigne sola. En Ajustes de la app hay un botón "Abrir PDFs siempre con PDF Biblioteca" que lleva a la pantalla de apps predeterminadas del sistema, con una instrucción breve.

### 3.3 files

Operaciones sobre `java.io.File` (con acceso total al almacenamiento): renombrar, mover a una carpeta, copiar o duplicar, borrar (con confirmación) y compartir (`FileProvider` + `ACTION_SEND`). Cada operación actualiza Room y notifica a MediaStore con `MediaScannerConnection`. Si falla (sin espacio, nombre repetido, sin permisos), se muestra un mensaje claro y no queda ningún cambio a medias.

### 3.4 pages

Con **PdfBox-Android** (`com.tom-roush:pdfbox-android`):

- Pantalla de miniaturas en cuadrícula, con selección múltiple y arrastrar para reordenar.
- Acciones: **quitar**, **rotar** (90°), **reordenar**, **extraer** las seleccionadas a un PDF nuevo y **unir** varios PDFs (desde la biblioteca) en uno nuevo.
- **Guardado seguro**: siempre se escribe primero a un archivo temporal. Luego el usuario elige "Guardar como nuevo" o "Reemplazar original". Al reemplazar, el original se cambia por el temporal en un solo paso (rename), así que nunca queda un archivo corrupto.
- Las operaciones largas muestran progreso y corren fuera del hilo principal.
- **Copiar y pegar páginas entre documentos** se resuelve con extraer más unir; no hay un portapapeles de páginas aparte.

### 3.5 annotations (última fase)

- **Resaltar**: con el texto seleccionado (API nativa) se crea un `PDAnnotationTextMarkup` (highlight) en el PDF, con 3 colores.
- **Nota**: tocar y mantener crea un `PDAnnotationText` (ícono de nota con texto).
- Se guardan dentro del PDF (estándar), así que son visibles en cualquier lector. Usan el mismo guardado seguro de `pages`.
- Para verlas, `PdfRenderer` muestra las anotaciones que ya existen en el PDF. Tras guardar, la página se vuelve a renderizar.
- En dispositivos sin la API de texto nativa, solo están disponibles las notas, no el resaltado.

## 4. Interfaz

- **Inicio = Biblioteca**:
  - Barra superior con buscador.
  - Pestañas: **Recientes**, **Nuevos** y **Todos**.
  - Menú lateral o selector con **Favoritos** y **Colecciones**.
  - Cada elemento muestra miniatura, nombre, tamaño, fecha y la página donde quedó.
  - Ordenar por nombre, fecha o tamaño.
  - Tocar abre el documento; mantener presionado abre la selección múltiple con acciones (renombrar, mover, copiar, borrar, compartir, colección, unir).
- **Visor**: pantalla completa. Un toque muestra u oculta una barra superior (nombre, buscar, modo noche, más opciones) y una inferior (deslizador de páginas y número). En "más opciones" están: editar páginas, anotar, ir a página, compartir e info.
- **Primer uso**: una sola pantalla que explica el permiso de acceso a archivos y tiene un botón que lleva al ajuste del sistema. Si el permiso no se concede, la app funciona igual para PDFs abiertos desde otras apps, pero la biblioteca queda vacía con un aviso.

## 5. Fases de entrega

Cada fase termina con un APK instalable y probado por el usuario.

1. **Base**: proyecto Gradle, workflow de GitHub Actions (build + APK como artifact), firma fija, tema Material You, visor básico (render, scroll, zoom) y `intent-filter` para "Abrir con".
2. **Biblioteca**: permiso, índice MediaStore→Room, Recientes, Nuevos y Todos, búsqueda, miniaturas y ordenar.
3. **Visor completo**: cambio rápido de documento (slot del documento anterior), modo noche, recordar página, ir a página, texto (búsqueda y copia, con la alternativa por PdfBox) y botón de app predeterminada.
4. **Archivos y organización**: renombrar, mover, copiar, borrar, compartir, favoritos y colecciones.
5. **Edición de páginas**: quitar, rotar, reordenar, extraer y unir, con guardado seguro.
6. **Anotaciones**: resaltar y notas.

## 6. Manejo de errores

- PDF dañado o protegido con contraseña: mensaje claro ("No se puede abrir este PDF" o "PDF protegido con contraseña: no soportado aún"). La app no se cierra.
- Archivo borrado por fuera: se quita del índice en la siguiente sincronización. Si el usuario lo toca antes, aparece el aviso "El archivo ya no existe".
- Errores de escritura: guardado seguro (temporal + rename) y mensaje con la causa.
- Memoria: el `LruCache` está acotado y se limpia en `onTrimMemory`.

## 7. Pruebas

- **Unitarias (JVM)**, que corren en GitHub Actions: lógica de sincronización del índice, regla de "Nuevos", búsqueda (Room en memoria) y operaciones de páginas con PdfBox sobre PDFs de prueba incluidos en `src/test/resources`.
- **Manual en el dispositivo** al final de cada fase, con una lista corta de verificación que el orquestador entrega junto al APK.
- **Rendimiento objetivo** (medido a mano en el dispositivo): arranque en frío < 1 s, primera página de un PDF típico < 300 ms, cambio entre documentos recientes < 200 ms.

## 8. Fuera de alcance (por ahora)

PDFs con contraseña, editar o pegar texto dentro del PDF, formularios, firma digital, sincronización en la nube y publicación en Play Store.
