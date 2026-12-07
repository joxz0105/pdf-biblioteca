# Fase 3 — Visor completo: Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** El visor pasa de "ver páginas" a un lector completo:
- volver a un documento recién cerrado es instantáneo (el documento anterior queda abierto en un slot);
- recuerda la página donde quedaste en cada PDF de la biblioteca y la biblioteca la muestra;
- un toque muestra u oculta barras: arriba nombre, buscar y menú (ir a página, modo noche, copiar texto); abajo deslizador de páginas;
- modo noche (colores invertidos al dibujar, sin volver a renderizar);
- buscar texto dentro del PDF y copiar el texto de una página (con PdfBox-Android, funciona en cualquier Android 13+);
- en la biblioteca, una explicación para dejar la app como predeterminada para PDFs.

**Architecture:**
- **Datos:** el DAO gana `byPath`, `setLastPage` y una actualización dirigida para la sincronización (que ya no pisa `lastPage` ni `lastOpenedAt`). Se activa la exportación del esquema de Room para poder migrar en la Fase 4.
- **Visor (lógica):** `ParkingSlot` (un slot genérico, testeable) guarda el documento anterior. `ViewerViewModel` maneja documento actual + estacionado, el caché de bitmaps por sesión, la página actual (guardada con retraso) y el modo noche.
- **Texto:** `TextMatcher` (lógica pura: plegar acentos y mayúsculas, encontrar, fragmento) y `PdfText` (PdfBox-Android: texto por página y búsqueda como `Flow`).
- **UI:** `ViewerScreen` gana barras, deslizador, diálogo "Ir a página", modo noche y búsqueda. `LibraryScreen` muestra "Pág. X de N" y el diálogo de app predeterminada.

**Tech Stack:** el de las fases 1 y 2, más `com.tom-roush:pdfbox-android:2.0.27.0`.

Spec: `docs/superpowers/specs/2026-12-06-pdf-biblioteca-design.md` (secciones 3.2, 4 y 5.3).

## Global Constraints

- Paquete `app.pdfbiblioteca`. Código del visor en `app.pdfbiblioteca.viewer`, de la biblioteca en `app.pdfbiblioteca.library`.
- `minSdk = 33`, `compileSdk = 35`, `targetSdk = 35`, JVM 17. Las versiones existentes no se tocan. La única dependencia nueva permitida es `com.tom-roush:pdfbox-android:2.0.27.0` (Tarea 4).
- **Se compila en la PC.** Comando de verificación, desde Git Bash en la raíz del repo:
  `ANDROID_HOME='D:\Android\sdk' GRADLE_USER_HOME='D:\Android\gradle-home' /d/Android/gradle-8.11.1/bin/gradle testDebugUnitTest assembleRelease --console=plain`
  Debe terminar en `BUILD SUCCESSFUL`, con todas las pruebas en verde y sin warnings nuevos del compilador. Para iterar: `... gradle testDebugUnitTest --tests '<clase>' --console=plain`. El orquestador hace `git push`; los implementadores solo hacen commit.
- Nunca se tocan `keystore/`, `keystore.properties`, `local.properties` ni `.github/`.
- Todos los tiempos son epoch millis. Páginas: índice **base 0** en código y datos (`lastPage = 0` es la primera página); en la UI se muestran base 1.
- Textos de UI en español.
- Disco, base de datos, PdfRenderer y PdfBox nunca corren en el hilo principal. `PdfRenderer` solo se usa en el hilo de su `PdfSession`; un `PDDocument` de PdfBox solo se usa de a un hilo a la vez (Mutex).
- La firma pública `ViewerScreen(uri: Uri, onBack: () -> Unit)` no cambia. `MainActivity` no cambia salvo que una tarea lo diga.
- No se usa `material-icons-extended`: solo los íconos de `Icons.Default` / `Icons.AutoMirrored` que ya trae Material3.
- La versión del esquema de Room sigue en **1** (no hay columnas nuevas: `lastPage` ya existe).
- Commits con formato `tipo: descripción`, terminados en una línea en blanco y luego `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.

## Estructura de archivos

```
app/build.gradle.kts                                         (modificar: ksp arg de esquema; pdfbox en T4)
gradle/libs.versions.toml                                    (modificar en T4)
app/proguard-rules.pro                                       (modificar en T4)
app/schemas/app.pdfbiblioteca.library.LibraryDatabase/1.json (generado en T1, se commitea)
app/src/main/java/app/pdfbiblioteca/PdfBibliotecaApp.kt      (modificar)
app/src/main/java/app/pdfbiblioteca/library/
    DocumentDao.kt  LibraryDatabase.kt  LibraryRepository.kt (modificar, T1)
    LibraryScreen.kt                                         (modificar, T5)
app/src/main/java/app/pdfbiblioteca/viewer/
    ViewerPrefs.kt (crear, T1)  ParkingSlot.kt (crear, T2)
    SizedLruCache.kt  PdfSession.kt  ViewerViewModel.kt      (modificar, T2)
    ViewerScreen.kt                                          (modificar, T2 mínimo; T3; T4)
    TextMatcher.kt  PdfText.kt                               (crear, T4)
app/src/test/java/app/pdfbiblioteca/library/DocumentDaoTest.kt   (modificar, T1)
app/src/test/java/app/pdfbiblioteca/viewer/
    SizedLruCacheTest.kt (modificar)  ParkingSlotTest.kt (crear)  (T2)
    TextMatcherTest.kt  PdfTextTest.kt                       (crear, T4)
```

Conteo de pruebas esperado: hoy 30 → T1: 33 → T2: 38 → T3: 38 → T4: 45 → T5: 45.

---

### Tarea 1: Datos — página recordada, sincronización que no pisa, esquema exportado

**Files:**
- Modify: `app/src/main/java/app/pdfbiblioteca/library/DocumentDao.kt`
- Modify: `app/src/main/java/app/pdfbiblioteca/library/LibraryDatabase.kt`
- Modify: `app/src/main/java/app/pdfbiblioteca/library/LibraryRepository.kt`
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/java/app/pdfbiblioteca/PdfBibliotecaApp.kt`
- Create: `app/src/main/java/app/pdfbiblioteca/viewer/ViewerPrefs.kt`
- Test: `app/src/test/java/app/pdfbiblioteca/library/DocumentDaoTest.kt`

**Interfaces:**
- Produces: `DocumentDao.byPath(path: String): Document?` (suspend), `DocumentDao.setLastPage(id: Long, page: Int)` (suspend); `LibraryRepository.documentForUri(uri: Uri): Document?` (suspend), `LibraryRepository.saveLastPage(id: Long, page: Int)` (suspend); `ViewerPrefs(context).nightMode: Boolean`; `PdfBibliotecaApp.appScope: CoroutineScope`, `PdfBibliotecaApp.viewerPrefs: ViewerPrefs`.

Por qué: la sincronización hoy hace `@Update` con copias leídas antes del escaneo; si mientras tanto el visor guarda `lastPage` o la biblioteca marca `lastOpenedAt`, la sincronización los pisa. Desde esta fase `lastPage` se escribe seguido, así que se cambia a una actualización dirigida que solo toca los datos del archivo.

- [ ] **Paso 1: pruebas que fallan.** Agregar a `DocumentDaoTest`:

```kotlin
    @Test fun porRuta_encuentraONulo() = runBlocking {
        insert(doc("a.pdf"))
        assertEquals("a.pdf", dao.byPath("/s/a.pdf")?.name)
        assertEquals(null, dao.byPath("/s/zzz.pdf"))
    }

    @Test fun ultimaPagina_seGuarda() = runBlocking {
        insert(doc("a.pdf"))
        val id = dao.all().single().id
        dao.setLastPage(id, 12)
        assertEquals(12, dao.all().single().lastPage)
    }

    @Test fun sincronizacion_noPisaPaginaNiApertura() = runBlocking {
        insert(doc("a.pdf"))
        val stale = dao.all().single()
        dao.markOpened(stale.id, 100)
        dao.setLastPage(stale.id, 7)
        dao.applySync(SyncPlan(emptyList(), listOf(stale.copy(name = "nuevo.pdf", modifiedAt = 5, pageCount = null)), emptyList()))
        val after = dao.all().single()
        assertEquals("nuevo.pdf", after.name)
        assertEquals(5L, after.modifiedAt)
        assertEquals(100L, after.lastOpenedAt)
        assertEquals(7, after.lastPage)
    }
```

Correr `--tests 'app.pdfbiblioteca.library.DocumentDaoTest'`: falla por `byPath`/`setLastPage` sin resolver.

- [ ] **Paso 2: DAO.** En `DocumentDao.kt`:
  - Quitar `@Update protected abstract suspend fun updateAll(...)` y el import de `androidx.room.Update`.
  - Agregar:

```kotlin
    @Query(
        "UPDATE documents SET name = :name, sizeBytes = :sizeBytes, modifiedAt = :modifiedAt, pageCount = :pageCount " +
            "WHERE id = :id"
    )
    protected abstract suspend fun updateFileInfo(id: Long, name: String, sizeBytes: Long, modifiedAt: Long, pageCount: Int?)

    @Query("SELECT * FROM documents WHERE path = :path LIMIT 1")
    abstract suspend fun byPath(path: String): Document?

    @Query("UPDATE documents SET lastPage = :page WHERE id = :id")
    abstract suspend fun setLastPage(id: Long, page: Int)
```

  - En `applySync`, reemplazar `if (plan.updates.isNotEmpty()) updateAll(plan.updates)` por:

```kotlin
        // Solo los datos del archivo: no pisa lastPage, lastOpenedAt ni favorite escritos mientras se escaneaba.
        plan.updates.forEach { updateFileInfo(it.id, it.name, it.sizeBytes, it.modifiedAt, it.pageCount) }
```

- [ ] **Paso 3: esquema exportado.** En `LibraryDatabase.kt` cambiar `exportSchema = false` por `exportSchema = true` (la versión sigue en 1). En `app/build.gradle.kts`, después del bloque `android { ... }`:

```kotlin
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
```

  Al compilar se genera `app/schemas/app.pdfbiblioteca.library.LibraryDatabase/1.json`; ese archivo se agrega al commit (sirve para escribir la migración de la Fase 4).

- [ ] **Paso 4: repositorio.** En `LibraryRepository.kt` (import `android.net.Uri`):

```kotlin
    /** Documento de la biblioteca para un `file://` (los PDFs abiertos desde la biblioteca); null para otros URIs. */
    suspend fun documentForUri(uri: Uri): Document? =
        if (uri.scheme == "file") uri.path?.let { dao.byPath(it) } else null

    suspend fun saveLastPage(id: Long, page: Int) = dao.setLastPage(id, page)
```

- [ ] **Paso 5: preferencias del visor.** Crear `viewer/ViewerPrefs.kt`:

```kotlin
package app.pdfbiblioteca.viewer

import android.content.Context

class ViewerPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("viewer", Context.MODE_PRIVATE)

    var nightMode: Boolean
        get() = prefs.getBoolean(KEY_NIGHT, false)
        set(value) = prefs.edit().putBoolean(KEY_NIGHT, value).apply()

    private companion object {
        const val KEY_NIGHT = "night_mode"
    }
}
```

- [ ] **Paso 6: `PdfBibliotecaApp`.** Agregar (imports de coroutines y `ViewerPrefs`):

```kotlin
    /** Para escrituras que deben terminar aunque la pantalla se cierre (p. ej. guardar la página). */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val viewerPrefs: ViewerPrefs by lazy { ViewerPrefs(this) }
```

- [ ] **Paso 7: verificar y commit.** Comando completo: 33 pruebas en verde, `BUILD SUCCESSFUL`, y existe `app/schemas/.../1.json`. Commit `feat: página recordada en el índice y sincronización que no pisa datos del usuario`.

---

### Tarea 2: Visor — slot del documento anterior, página actual y modo noche (lógica)

**Files:**
- Create: `app/src/main/java/app/pdfbiblioteca/viewer/ParkingSlot.kt`
- Modify: `app/src/main/java/app/pdfbiblioteca/viewer/SizedLruCache.kt`
- Modify: `app/src/main/java/app/pdfbiblioteca/viewer/PdfSession.kt`
- Modify: `app/src/main/java/app/pdfbiblioteca/viewer/ViewerViewModel.kt`
- Modify: `app/src/main/java/app/pdfbiblioteca/viewer/ViewerScreen.kt` (solo lo mínimo para compilar)
- Test: `app/src/test/java/app/pdfbiblioteca/viewer/ParkingSlotTest.kt`, `SizedLruCacheTest.kt`

**Interfaces:**
- Consumes: T1 (`LibraryRepository.documentForUri/saveLastPage`, `PdfBibliotecaApp.appScope/viewerPrefs`), `Formatters.displayName(name: String): String`.
- Produces:
  - `ViewerState.Ready(session: PdfSession, title: String, initialPage: Int)`.
  - `ViewerViewModel`: `nightMode: StateFlow<Boolean>`, `toggleNightMode()`, `onPageChanged(page: Int)`, `cachedBitmap(session, index, widthPx)`, `suspend pageBitmap(session, index, widthPx)`, `open(uri)`, `close()`.
  - `PdfSession.id: Int`; `SizedLruCache.removeIf(predicate: (K) -> Boolean)`; `ParkingSlot<K, V : Closeable>` con `park`, `take`, `peek`, `clear`.

- [ ] **Paso 1: pruebas que fallan.** Crear `ParkingSlotTest.kt`:

```kotlin
package app.pdfbiblioteca.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable

class ParkingSlotTest {
    private class Res : Closeable {
        var closed = false
        override fun close() { closed = true }
    }

    @Test fun take_devuelveLoEstacionadoYVacia() {
        val slot = ParkingSlot<String, Res>()
        val r = Res()
        slot.park("a", r)
        assertSame(r, slot.take("a"))
        assertNull(slot.take("a"))
        assertFalse(r.closed)
    }

    @Test fun take_otraClaveNoDevuelveNiVacia() {
        val slot = ParkingSlot<String, Res>()
        val r = Res()
        slot.park("a", r)
        assertNull(slot.take("b"))
        assertSame(r, slot.peek())
    }

    @Test fun park_reemplazaYCierraElAnterior() {
        val slot = ParkingSlot<String, Res>()
        val a = Res()
        val b = Res()
        slot.park("a", a)
        slot.park("b", b)
        assertTrue(a.closed)
        assertFalse(b.closed)
        assertSame(b, slot.take("b"))
    }

    @Test fun clear_cierraYVacia() {
        val slot = ParkingSlot<String, Res>()
        val r = Res()
        slot.park("a", r)
        slot.clear()
        assertTrue(r.closed)
        assertEquals(null, slot.peek())
    }
}
```

  Y agregar a `SizedLruCacheTest.kt` (mismo estilo que las pruebas existentes, cada valor con tamaño 1 o el `sizeOf` que ya usen):

```kotlin
    @Test fun removeIf_quitaSoloLasClavesQueCumplenYAjustaElTamano() {
        val cache = SizedLruCache<Int, String>(100) { it.length.toLong() }
        cache.put(1, "aa")
        cache.put(2, "bbb")
        cache.put(3, "c")
        cache.removeIf { it % 2 == 1 }
        assertEquals(null, cache.get(1))
        assertEquals("bbb", cache.get(2))
        assertEquals(null, cache.get(3))
        assertEquals(3L, cache.size)
    }
```

  Correr: fallan por `ParkingSlot` y `removeIf` sin resolver.

- [ ] **Paso 2: `ParkingSlot`.**

```kotlin
package app.pdfbiblioteca.viewer

import java.io.Closeable

/** Guarda un único elemento "estacionado" para reutilizarlo al instante. Al estacionar otro, cierra el anterior. */
class ParkingSlot<K : Any, V : Closeable> {
    private var key: K? = null
    private var value: V? = null

    @Synchronized fun park(k: K, v: V) {
        val old = value
        if (old != null && old !== v) old.close()
        key = k
        value = v
    }

    /** Devuelve y saca el elemento si su clave coincide; si no, lo deja donde está. */
    @Synchronized fun take(k: K): V? {
        if (key != k) return null
        val v = value
        key = null
        value = null
        return v
    }

    @Synchronized fun peek(): V? = value

    @Synchronized fun clear() {
        value?.close()
        key = null
        value = null
    }
}
```

- [ ] **Paso 3: `SizedLruCache.removeIf`.**

```kotlin
    @Synchronized fun removeIf(predicate: (K) -> Boolean) {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (predicate(e.key)) {
                size -= sizeOf(e.value)
                it.remove()
            }
        }
    }
```

- [ ] **Paso 4: `PdfSession.id`.** En la clase: `val id: Int = nextId.incrementAndGet()`; en el `companion object`: `private val nextId = java.util.concurrent.atomic.AtomicInteger()`. Nada más cambia.

- [ ] **Paso 5: `ViewerViewModel`.** Reemplazar el archivo completo por:

```kotlin
package app.pdfbiblioteca.viewer

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pdfbiblioteca.PdfBibliotecaApp
import app.pdfbiblioteca.library.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable

sealed interface ViewerState {
    data object Idle : ViewerState
    data object Loading : ViewerState
    data class Ready(val session: PdfSession, val title: String, val initialPage: Int) : ViewerState
    data class Error(val error: OpenError) : ViewerState
}

private data class PageKey(val sessionId: Int, val index: Int, val widthPx: Int)

/** Un documento abierto, o estacionado para volver a él al instante. Solo se toca desde el hilo principal. */
private class OpenDoc(
    val uri: Uri,
    val session: PdfSession,
    val title: String,
    val documentId: Long?,
    var page: Int,
) : Closeable {
    override fun close() = session.close()
}

private data class DocInfo(val title: String, val documentId: Long?, val lastPage: Int)

class ViewerViewModel(app: Application) : AndroidViewModel(app) {

    private val pdfApp = app as PdfBibliotecaApp
    private val library = pdfApp.library
    private val prefs = pdfApp.viewerPrefs

    private val _state = MutableStateFlow<ViewerState>(ViewerState.Idle)
    val state: StateFlow<ViewerState> = _state.asStateFlow()

    private val _nightMode = MutableStateFlow(false)
    val nightMode: StateFlow<Boolean> = _nightMode.asStateFlow()

    private val cache = SizedLruCache<PageKey, Bitmap>(Runtime.getRuntime().maxMemory() / 4) {
        it.allocationByteCount.toLong()
    }

    private val parked = ParkingSlot<Uri, OpenDoc>()
    private var current: OpenDoc? = null
    private var currentUri: Uri? = null
    private var openJob: Job? = null
    private var saveJob: Job? = null

    @Suppress("DEPRECATION")
    private val memoryCallbacks = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) {
            if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) cache.clear()
            else cache.trimTo(cache.size / 2)
        }
        override fun onConfigurationChanged(newConfig: Configuration) = Unit
        override fun onLowMemory() = cache.clear()
    }

    init {
        app.registerComponentCallbacks(memoryCallbacks)
        viewModelScope.launch { _nightMode.value = withContext(Dispatchers.IO) { prefs.nightMode } }
    }

    fun open(uri: Uri) {
        if (uri == currentUri && state.value !is ViewerState.Error) return
        // Primero se saca del slot (si estaba), después se estaciona el actual: así se puede alternar entre dos documentos.
        val reused = parked.take(uri)
        leaveCurrent()
        currentUri = uri
        if (reused != null) {
            current = reused
            purgeCache()
            _state.value = ViewerState.Ready(reused.session, reused.title, reused.page)
            return
        }
        purgeCache()
        _state.value = ViewerState.Loading
        openJob = viewModelScope.launch {
            val opened = withContext(NonCancellable) {
                val pair = coroutineScope {
                    val session = async { PdfSession.open(getApplication(), uri) }
                    val info = async { loadInfo(uri) }
                    session.await() to info.await()
                }
                if (!this@launch.isActive || currentUri != uri) {
                    (pair.first as? OpenResult.Success)?.session?.close()
                    null
                } else {
                    pair
                }
            } ?: return@launch
            val (result, info) = opened
            _state.value = when (result) {
                is OpenResult.Success -> {
                    val page = info.lastPage.coerceIn(0, result.session.pageCount - 1)
                    current = OpenDoc(uri, result.session, info.title, info.documentId, page)
                    ViewerState.Ready(result.session, info.title, page)
                }
                is OpenResult.Failure -> ViewerState.Error(result.error)
            }
        }
    }

    /** Vuelve a la biblioteca. El documento queda estacionado para reabrirlo al instante. */
    fun close() {
        leaveCurrent()
        purgeCache()
        _state.value = ViewerState.Idle
    }

    /** La UI informa la primera página visible (base 0). Se guarda con un pequeño retraso. */
    fun onPageChanged(page: Int) {
        val doc = current ?: return
        if (doc.page == page) return
        doc.page = page
        val id = doc.documentId ?: return
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            library.saveLastPage(id, page)
        }
    }

    fun toggleNightMode() {
        val value = !_nightMode.value
        _nightMode.value = value
        pdfApp.appScope.launch { prefs.nightMode = value }
    }

    fun cachedBitmap(session: PdfSession, index: Int, widthPx: Int): Bitmap? =
        cache.get(PageKey(session.id, index, widthPx))

    suspend fun pageBitmap(session: PdfSession, index: Int, widthPx: Int): Bitmap? {
        val key = PageKey(session.id, index, widthPx)
        cache.get(key)?.let { return it }
        if (current?.session !== session) return null
        return try {
            val bmp = session.render(index, widthPx)
            if (current?.session === session) {
                cache.put(key, bmp)
                bmp
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun leaveCurrent() {
        openJob?.cancel()
        openJob = null
        currentUri = null
        val doc = current ?: return
        current = null
        flushPage(doc)
        parked.park(doc.uri, doc)
        // El llamador hace purgeCache() después de fijar `current`, para no borrar los bitmaps del documento reutilizado.
    }

    /** Guarda ya la página del documento que se deja (sobrevive al cierre del ViewModel). */
    private fun flushPage(doc: OpenDoc) {
        saveJob?.cancel()
        saveJob = null
        val id = doc.documentId ?: return
        val page = doc.page
        pdfApp.appScope.launch { runCatching { library.saveLastPage(id, page) } }
    }

    /** Quita del caché los bitmaps de sesiones que ya no están ni abiertas ni estacionadas. */
    private fun purgeCache() {
        val keep = setOfNotNull(current?.session?.id, parked.peek()?.session?.id)
        cache.removeIf { it.sessionId !in keep }
    }

    private suspend fun loadInfo(uri: Uri): DocInfo = withContext(Dispatchers.IO) {
        val doc = try {
            library.documentForUri(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val title = doc?.let { Formatters.displayName(it.name) } ?: displayNameOf(uri)
        DocInfo(title, doc?.id, doc?.lastPage ?: 0)
    }

    private fun displayNameOf(uri: Uri): String {
        val name = runCatching {
            getApplication<Application>().contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: "PDF"
        return Formatters.displayName(name)
    }

    override fun onCleared() {
        current?.let { flushPage(it); it.close() }
        current = null
        parked.clear()
        cache.clear()
        getApplication<Application>().unregisterComponentCallbacks(memoryCallbacks)
    }

    private companion object {
        const val SAVE_DELAY_MS = 600L
    }
}
```

  Notas para el implementador:
  - Si `PdfSession.open` ya hace `withContext(Dispatchers.IO)` (lo hace), está bien llamarlo desde `async`.
  - Una sesión estacionada sigue abierta (es el objetivo); su caché de bitmaps se conserva. `PdfSession.render` en una sesión cerrada lanza `IllegalStateException`, que `pageBitmap` convierte en `null`.

- [ ] **Paso 6: `ViewerScreen` mínimo para compilar.** Solo:
  - `PageItem` y el prefetch pasan `session` a `vm.cachedBitmap(session, ...)` y `vm.pageBitmap(session, ...)`.
  - `PdfPages(vm, s.session)` sigue igual (la UI nueva es la Tarea 3).
  - Nada más.

- [ ] **Paso 7: verificar y commit.** Comando completo: 38 pruebas en verde. Commit `feat: el visor guarda la página y deja el documento anterior abierto para volver al instante`.

---

### Tarea 3: Visor — barras, deslizador, ir a página, modo noche y restaurar página (UI)

**Files:**
- Modify: `app/src/main/java/app/pdfbiblioteca/viewer/ViewerScreen.kt`

**Interfaces:**
- Consumes: T2 (`ViewerState.Ready(session, title, initialPage)`, `vm.nightMode`, `vm.toggleNightMode()`, `vm.onPageChanged(page)`, `vm.cachedBitmap/pageBitmap(session, ...)`).
- Produces: dentro de `ViewerScreen.kt`, un composable de barra superior con espacio para la acción de búsqueda (la usa la Tarea 4) y un menú ⋮ al que la Tarea 4 agrega un ítem.

Esta tarea es de UI; no hay pruebas nuevas (siguen 38). **No cambiar la lógica de zoom** (el `pointerInput` del pellizco, `applyZoom`, `pendingDy`, `committedScale`, el `graphicsLayer` ni el `LaunchedEffect(committedScale)`): fue corregida con cuidado en la Fase 1.

Requisitos exactos:

1. **Página inicial y guardado.**
   - `listState = rememberSaveable(session, saver = LazyListState.Saver) { LazyListState(firstVisibleItemIndex = ready.initialPage) }`.
   - `LaunchedEffect(session) { snapshotFlow { listState.firstVisibleItemIndex }.distinctUntilChanged().collect { vm.onPageChanged(it) } }`.
2. **Mostrar u ocultar barras con un toque.**
   - `var barsVisible by rememberSaveable(session) { mutableStateOf(true) }`.
   - En el `detectTapGestures` existente agregar `onTap = { barsVisible = !barsVisible }` (manteniendo `onDoubleTap` igual).
3. **Barra superior** (`AnimatedVisibility(barsVisible, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it })`, alineada arriba, encima del contenido):
   - `Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), tonalElevation = 3.dp)` con `Modifier.fillMaxWidth()`.
   - Adentro un `Row` con `statusBarsPadding()`, alto mínimo 56.dp y alineación vertical centrada:
     - `IconButton` con `Icons.AutoMirrored.Filled.ArrowBack`, `contentDescription = "Volver"`, que llama al mismo `back` que el `BackHandler`;
     - `Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = titleMedium, modifier = Modifier.weight(1f))`;
     - un hueco para acciones extra (`actions: @Composable RowScope.() -> Unit = {}`), que en esta tarea queda vacío;
     - `IconButton` con `Icons.Default.MoreVert` (`contentDescription = "Más opciones"`) que abre un `DropdownMenu` con:
       - **"Ir a página…"**: abre el diálogo del punto 6;
       - **"Modo noche"**: llama a `vm.toggleNightMode()`. Cuando está activo muestra `trailingIcon = { Icon(Icons.Default.Check, null) }`.
   - El menú recibe un parámetro `extraItems: @Composable ColumnScope.(close: () -> Unit) -> Unit = {}` para la Tarea 4.
4. **Barra inferior** (`AnimatedVisibility` análogo, desde abajo):
   - `Surface` igual a la superior, con `navigationBarsPadding()` y padding horizontal 16.dp.
   - Un `Row` con `Text("${page + 1} / $count", style = labelLarge)` y, si `count > 1`, un `Slider` con `Modifier.weight(1f).padding(start = 12.dp)`.
   - Del `Slider`:
     - `valueRange = 0f..(count - 1).toFloat()`;
     - mientras se arrastra muestra un valor local (`var dragging by remember { mutableStateOf<Float?>(null) }`; `value = dragging ?: page.toFloat()`);
     - `onValueChange = { v -> dragging = v; scope.launch { listState.scrollToItem(v.roundToInt()) } }`;
     - `onValueChangeFinished = { dragging = null }`.
   - `page` es `listState.firstVisibleItemIndex` (vía `derivedStateOf`).
   - La pastilla flotante "N / total" que ya existe se muestra **solo cuando las barras están ocultas**.
5. **Modo noche.**
   - `val night by vm.nightMode.collectAsStateWithLifecycle()`.
   - Fondo del visor: `Color.Black` si `night`; si no, el `surfaceContainerHighest` actual.
   - En `PageItem` (nuevo parámetro `night: Boolean`):
     - fondo del `Box` de la página: `Color.Black` si `night`, si no `Color.White`;
     - la `Image` usa `colorFilter = if (night) InvertFilter else null`, con
       `private val InvertFilter = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)))` a nivel de archivo.
   - No se vuelve a renderizar nada.
6. **Diálogo "Ir a página".** `AlertDialog`:
   - título "Ir a página";
   - `OutlinedTextField` con `KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go)`, `singleLine = true` y `supportingText = { Text("Entre 1 y $count") }`;
   - botón confirmar "Ir", habilitado solo si el número está en `1..count`. Al confirmar: `scope.launch { listState.scrollToItem(n - 1) }` y cerrar. También se confirma con la acción Go del teclado;
   - botón descartar "Cancelar".
7. `ViewerState.Ready` llega completo a `PdfPages` (cambiar la firma interna a `PdfPages(vm, ready: ViewerState.Ready, onBack: () -> Unit)`); `title` e `initialPage` salen de ahí.

- [ ] **Paso 1:** implementar lo anterior.
- [ ] **Paso 2:** verificar: comando completo, 38 pruebas en verde y `BUILD SUCCESSFUL` (incluye lint de release).
- [ ] **Paso 3:** commit `feat: barras del visor, deslizador, ir a página y modo noche`.

---

### Tarea 4: Texto — buscar en el PDF y copiar el texto de una página (PdfBox-Android)

**Files:**
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro`
- Modify: `app/src/main/java/app/pdfbiblioteca/PdfBibliotecaApp.kt`
- Create: `app/src/main/java/app/pdfbiblioteca/viewer/TextMatcher.kt`, `app/src/main/java/app/pdfbiblioteca/viewer/PdfText.kt`
- Modify: `app/src/main/java/app/pdfbiblioteca/viewer/ViewerViewModel.kt`, `app/src/main/java/app/pdfbiblioteca/viewer/ViewerScreen.kt`
- Test: `app/src/test/java/app/pdfbiblioteca/viewer/TextMatcherTest.kt`, `app/src/test/java/app/pdfbiblioteca/viewer/PdfTextTest.kt`

**Interfaces:**
- Consumes: T2 y T3 (estado del visor, barra superior con `actions` y `extraItems`).
- Produces: `TextMatcher.fold/find/snippet`; `PdfText.open(context, uri): PdfText?`, `PdfText.pageText(index)`, `PdfText.search(query): Flow<SearchHit>`; `SearchHit(pageIndex: Int, snippet: String)`; en el VM `search: StateFlow<SearchState?>`, `openSearch()`, `closeSearch()`, `runSearch(query)`, `moveHit(delta)`, `copyPageText(page): CopyResult`.

- [ ] **Paso 1: dependencia.**
  - En `libs.versions.toml`: `pdfbox = "2.0.27.0"` y `pdfbox-android = { group = "com.tom-roush", name = "pdfbox-android", version.ref = "pdfbox" }`.
  - En `app/build.gradle.kts`: `implementation(libs.pdfbox.android)`.
  - En `PdfBibliotecaApp`: sobrescribir `onCreate()` con `super.onCreate()` + `PDFBoxResourceLoader.init(applicationContext)` (import `com.tom_roush.pdfbox.android.PDFBoxResourceLoader`).
  - En `proguard-rules.pro`, reemplazar el comentario por:

```
# PdfBox-Android: el decodificador JPEG2000 es opcional y no se incluye.
-dontwarn com.gemalto.jp2.**
```

  - Si R8 pide más reglas `-dontwarn` para clases opcionales ausentes, agregarlas una por una y reportarlas. **No** usar `-keep class com.tom_roush.** { *; }` salvo que una prueba en el dispositivo lo exija; reportarlo como duda.

- [ ] **Paso 2: pruebas de `TextMatcher` (fallan).**

```kotlin
package app.pdfbiblioteca.viewer

import org.junit.Assert.assertEquals
import org.junit.Test

class TextMatcherTest {
    @Test fun fold_quitaAcentosYMayusculasSinCambiarLargo() {
        val s = "Facturación ÑANDÚ\nfin"
        assertEquals("facturacion nandu fin", TextMatcher.fold(s))
        assertEquals(s.length, TextMatcher.fold(s).length)
    }

    @Test fun find_ignoraAcentosMayusculasYSaltosDeLinea() {
        assertEquals(6, TextMatcher.find("Total\nFacturación anual", "facturacion"))
        assertEquals(0, TextMatcher.find("Total\nanual", "total anual"))
        assertEquals(-1, TextMatcher.find("nada aquí", "factura"))
    }

    @Test fun find_consultaVaciaNoEncuentra() {
        assertEquals(-1, TextMatcher.find("algo", "   "))
    }

    @Test fun snippet_recortaConPuntosSuspensivos() {
        val text = "a".repeat(100) + " clave " + "b".repeat(100)
        val i = TextMatcher.find(text, "clave")
        val s = TextMatcher.snippet(text, i, "clave".length, radius = 10)
        assertEquals("…" + "a".repeat(9) + " clave " + "b".repeat(9) + "…", s)
    }

    @Test fun snippet_sinRecorteAlBordeYConEspaciosNormalizados() {
        val text = "clave\n\nfinal"
        assertEquals("clave final", TextMatcher.snippet(text, 0, 5, radius = 40))
    }
}
```

- [ ] **Paso 3: `TextMatcher`.**

```kotlin
package app.pdfbiblioteca.viewer

import java.text.Normalizer

/** Búsqueda insensible a mayúsculas, acentos y saltos de línea. `fold` conserva el largo, así los índices sirven en el texto original. */
object TextMatcher {

    fun fold(text: String): String {
        val out = CharArray(text.length)
        for (i in text.indices) out[i] = foldChar(text[i])
        return String(out)
    }

    /** Índice (en el texto original) de la primera coincidencia, o -1. */
    fun find(text: String, query: String): Int {
        val q = fold(query.trim()).replace(Regex(" +"), " ")
        if (q.isEmpty()) return -1
        return fold(text).indexOf(q)
    }

    /** Fragmento alrededor de la coincidencia, en una sola línea, con "…" donde se recorta. */
    fun snippet(text: String, index: Int, length: Int, radius: Int = 40): String {
        val start = (index - radius).coerceAtLeast(0)
        val end = (index + length + radius).coerceAtMost(text.length)
        val body = text.substring(start, end).replace(Regex("\\s+"), " ").trim()
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return prefix + body + suffix
    }

    private fun foldChar(c: Char): Char {
        if (c.isWhitespace()) return ' '
        val base = if (c.code < 128) c else Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0]
        return base.lowercaseChar()
    }
}
```

  Correr `--tests 'app.pdfbiblioteca.viewer.TextMatcherTest'`: 5 en verde. (Si `snippet_recortaConPuntosSuspensivos` falla por el `trim`, ajustar el **código**, no la prueba: la prueba define el formato.)

- [ ] **Paso 4: prueba de `PdfText` con Robolectric (falla).** Crea un PDF de verdad con PdfBox dentro de la prueba:

```kotlin
package app.pdfbiblioteca.viewer

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfTextTest {
    private lateinit var context: Context
    private lateinit var file: File

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        file = File(context.cacheDir, "prueba.pdf")
        PDDocument().use { doc ->
            listOf("Primera pagina sin nada", "Resumen de Facturación anual", "Otra Facturación más").forEach { line ->
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText(line)
                    cs.endText()
                }
            }
            doc.save(file)
        }
    }

    @Test fun textoDeUnaPagina() = runBlocking {
        val text = PdfText.open(context, Uri.fromFile(file))
        assertNotNull(text)
        text!!.use { assertTrue(it.pageText(1).contains("Facturación")) }
    }

    @Test fun busqueda_devuelvePaginasConFragmento() = runBlocking {
        PdfText.open(context, Uri.fromFile(file))!!.use { t ->
            val hits = t.search("facturacion").toList()
            assertEquals(listOf(1, 2), hits.map { it.pageIndex })
            assertTrue(hits[0].snippet.contains("Facturación"))
        }
    }
}
```

- [ ] **Paso 5: `PdfText`.**

```kotlin
package app.pdfbiblioteca.viewer

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable

data class SearchHit(val pageIndex: Int, val snippet: String)

/** Texto de un PDF con PdfBox. Un `PDDocument` no es thread-safe: todo acceso pasa por `lock`. */
class PdfText private constructor(private val doc: PDDocument) : Closeable {
    private val lock = Mutex()
    private var closed = false

    val pageCount: Int get() = doc.numberOfPages

    suspend fun pageText(index: Int): String = withContext(Dispatchers.IO) {
        lock.withLock { extract(index) }
    }

    /** Una coincidencia por página (la primera), en orden. Se cancela entre páginas. */
    fun search(query: String): Flow<SearchHit> = flow {
        for (i in 0 until pageCount) {
            currentCoroutineContext().ensureActive()
            val text = lock.withLock { extract(i) }
            val at = TextMatcher.find(text, query)
            if (at >= 0) emit(SearchHit(i, TextMatcher.snippet(text, at, query.trim().length)))
        }
    }.flowOn(Dispatchers.IO)

    private fun extract(index: Int): String {
        check(!closed) { "PdfText cerrado" }
        val stripper = PDFTextStripper()
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        return stripper.getText(doc)
    }

    override fun close() {
        runBlocking {
            lock.withLock {
                if (!closed) {
                    closed = true
                    runCatching { doc.close() }
                }
            }
        }
    }

    companion object {
        /** null si no se puede leer (dañado, protegido, sin permiso). */
        suspend fun open(context: Context, uri: Uri): PdfText? = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    PdfText(PDDocument.load(input, MemoryUsageSetting.setupTempFileOnly()))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                null
            }
        }
    }
}
```

  Notas:
  - `PDDocument.load` con `setupTempFileOnly()` copia el flujo a archivos temporales: no mantiene el PDF entero en memoria.
  - **`close()` no debe llamarse desde el hilo principal** (puede esperar a una extracción en curso). El VM lo cierra en `appScope`.

  Correr ambas pruebas: 45 en total en verde. Si `PdfTextTest` no puede correr bajo Robolectric por la carga de recursos de PdfBox, **parar y reportar BLOCKED con el error**; no desactivar la prueba.

- [ ] **Paso 6: VM.** Agregar a `ViewerViewModel`:

```kotlin
data class SearchState(
    val query: String = "",
    val hits: List<SearchHit> = emptyList(),
    val running: Boolean = false,
    val selected: Int = -1,
    val failed: Boolean = false,
)

enum class CopyResult { Copied, Empty, Failed }
```

  Y en la clase:
  - `private var text: PdfText? = null`, `private var textUri: Uri? = null`, `private val textLock = Mutex()`.
  - `private suspend fun textForCurrent(): PdfText?`:
    - Bajo `textLock`: si `textUri == currentUri` y `text != null`, lo devuelve.
    - Si no, cierra el anterior en `appScope`, abre `PdfText.open(app, uri)` para el `currentUri` de ese momento y lo guarda.
    - Si `currentUri` cambió mientras abría, cierra lo abierto y devuelve null.
  - `private val _search = MutableStateFlow<SearchState?>(null)`, `val search: StateFlow<SearchState?>`, `private var searchJob: Job? = null`.
  - `fun openSearch() { if (_search.value == null) _search.value = SearchState() }`.
  - `fun closeSearch() { searchJob?.cancel(); _search.value = null }`.
  - `fun runSearch(query: String)`:
    - Cancela la búsqueda anterior y pone `SearchState(query, running = true)`.
    - Lanza un job: `val t = textForCurrent()`. Si es null: `failed = true`, `running = false`.
    - Si no: `t.search(query).collect { hit -> _search.update { it?.copy(hits = it.hits + hit, selected = if (it.selected < 0) 0 else it.selected) } }`. Al terminar, `running = false`.
    - Todo protegido contra excepciones (no `CancellationException`), que dejan `failed = true`.
  - `fun moveHit(delta: Int)`: con hits no vacíos, `selected = (selected + delta).mod(hits.size)`.
  - `suspend fun copyPageText(page: Int): CopyResult`:
    - Obtiene `textForCurrent()` y luego `pageText(page)`. Error → `Failed`; texto en blanco → `Empty`.
    - Si hay texto: `ClipboardManager.setPrimaryClip(ClipData.newPlainText("Página ${page + 1}", texto.trim()))` (desde el hilo principal) → `Copied`.
  - En `leaveCurrent()` y `onCleared()`: `closeSearch()` y cerrar `text` en `appScope` (`textUri = null`). El texto **no** se estaciona con el documento.

- [ ] **Paso 7: UI.**
  - **Acción de búsqueda.** En `actions` de la barra superior va `IconButton(Icons.Default.Search, contentDescription = "Buscar en el PDF") { vm.openSearch() }`.
  - **Modo búsqueda.** Con `search != null`, la barra superior se reemplaza por una barra de búsqueda que se mantiene visible aunque se toque la página:
    - `IconButton` con `Icons.Default.Close` ("Cerrar búsqueda") → `vm.closeSearch()`;
    - un `TextField` de una línea, enfocado al abrir, con `placeholder "Buscar en el documento"`, `ImeAction.Search` y `onSearch → vm.runSearch(texto)` que además oculta el teclado;
    - `IconButton`s `Icons.Default.KeyboardArrowUp` / `KeyboardArrowDown` ("Anterior" / "Siguiente") → `vm.moveHit(-1/+1)`, habilitados con hits.
  - **Línea de estado** debajo de la barra de búsqueda (`Surface` del mismo estilo, `bodySmall`):
    - si `running` y no hay hits: "Buscando…" con un `LinearProgressIndicator` indeterminado;
    - con hits: "${selected + 1} de ${hits.size}${if (running) "+" else ""} · pág. ${hit.pageIndex + 1}" y en la línea siguiente el `snippet` (2 líneas máx., ellipsis);
    - sin `running`, sin hits y con `query` no vacío: "Sin resultados";
    - con `failed`: "No se pudo leer el texto de este PDF".
  - **Salto al resultado.** `LaunchedEffect(search?.selected, search?.hits?.getOrNull(selected)?.pageIndex) { page?.let { listState.scrollToItem(it) } }`.
  - **Atrás.** Mientras la búsqueda está abierta, el `BackHandler` primero cierra la búsqueda.
  - **Menú.** En `extraItems` del menú ⋮ va el ítem "Copiar texto de esta página":
    - cierra el menú y lanza `vm.copyPageText(page)`;
    - con `Empty` muestra `Toast` "Esta página no tiene texto (puede ser una imagen escaneada)";
    - con `Failed` muestra `Toast` "No se pudo leer el texto de este PDF";
    - con `Copied` no muestra nada propio: Android 13+ ya muestra el aviso de portapapeles.

- [ ] **Paso 8: verificar y commit.** Comando completo: 45 pruebas en verde, `BUILD SUCCESSFUL` (R8 incluido). Reportar cuánto creció el APK release (tamaño de `app/build/outputs/apk/release/app-release.apk` antes y después). Commit `feat: buscar texto en el PDF y copiar el texto de una página`.

---

### Tarea 5: Biblioteca — "Pág. X de N" y cómo dejarla como app predeterminada

**Files:**
- Modify: `app/src/main/java/app/pdfbiblioteca/library/LibraryScreen.kt`

**Interfaces:**
- Consumes: `Document.lastPage` (base 0, lo escribe el visor desde la T2) y `Document.pageCount`.

Requisitos:

1. **Fila de la biblioteca** (`DocumentRow`). El dato de páginas que hoy es `doc.pageCount?.let { "$it págs" }` pasa a ser:
   - `"Pág. ${doc.lastPage + 1} de ${doc.pageCount}"` si `doc.lastPage > 0` y `doc.pageCount != null`;
   - si no, el texto actual.
2. **Menú ⋮ de la biblioteca** (`LibraryMenu`): nuevo ítem "Usar como app predeterminada", después de "Abrir un archivo…". Abre un `AlertDialog`:
   - título "Abrir PDFs siempre aquí";
   - texto (literal):

```
Android no deja que una app se ponga sola como predeterminada. Para que los PDFs se abran siempre con PDF Biblioteca:

1. Abre un PDF desde Archivos, WhatsApp o el navegador.
2. Elige «PDF Biblioteca».
3. Toca «Siempre».

Si los PDFs se abren directamente con otra app, ve a Ajustes › Apps › esa app › Abrir de forma predeterminada › Borrar preferencias predeterminadas, y repite los pasos.
```

   - botón confirmar "Entendido" (cierra);
   - botón descartar "Abrir Ajustes de apps": lanza `Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)` dentro de `runCatching` y cierra.
   - El texto del diálogo va en un `Column` con `verticalScroll` por si la pantalla es chica.

- [ ] **Paso 1:** implementar.
- [ ] **Paso 2:** verificar: comando completo, 45 pruebas en verde.
- [ ] **Paso 3:** commit `feat: la biblioteca muestra la página donde quedaste y explica cómo hacerla predeterminada`.

**Checklist manual en el dispositivo** (el orquestador la entrega con el APK):
1. Abrir un PDF largo desde la biblioteca, ir a la página 20, volver: la fila dice "Pág. 20 de N". Volver a abrirlo: abre en la 20 y al instante.
2. Abrir el PDF A, volver, abrir el B, volver, abrir el B otra vez: instantáneo. Abrir el A: carga normal (solo se guarda uno anterior) y en su página.
3. Un toque oculta y muestra las barras. El deslizador recorre el documento. "Ir a página…" salta bien.
4. "Modo noche": páginas con colores invertidos al instante. Sigue activo al cerrar y reabrir la app.
5. Buscar una palabra que esté en el PDF (sin tildes ni mayúsculas): salta a la primera página con coincidencia y muestra "1 de N · pág. X" con el fragmento. ▲▼ recorren los resultados. Atrás cierra la búsqueda.
6. "Copiar texto de esta página" en un PDF con texto: aparece el aviso de Android y se puede pegar en otra app. En un PDF escaneado: avisa que no tiene texto.
7. El zoom con pellizco y doble toque sigue funcionando como antes.
8. Biblioteca → ⋮ → "Usar como app predeterminada": aparece la explicación.

---

## Fuera de alcance de la Fase 3

- Selección libre de texto con el dedo y resaltado sobre la página (Fase 6, con la API nativa donde exista).
- Marcar la coincidencia dentro de la página: la búsqueda salta a la página y muestra el fragmento.
- Recordar la página de PDFs abiertos con "Abrir con" desde otras apps (URIs `content://` sin ruta): solo se recuerda mientras siguen en el slot del documento anterior.
- Compartir e info del documento (Fase 4).
