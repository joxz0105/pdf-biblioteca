# Fase 2 — Biblioteca: Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** La pantalla de inicio pasa a ser la Biblioteca:
- pide el permiso "Acceso a todos los archivos";
- indexa todos los PDFs del teléfono (MediaStore → Room);
- muestra pestañas Recientes / Nuevos / Todos, búsqueda instantánea por nombre, orden y miniaturas;
- al tocar un PDF lo abre en el visor de la Fase 1.

**Architecture:** Paquete nuevo `app.pdfbiblioteca.library`:
- **Lógica pura** (testeable en la JVM): `FtsQuery`, `LibrarySync` y `Formatters`.
- **Persistencia:** Room (`Document`, `DocumentFts`, `DocumentDao`, `LibraryDatabase`), probada con Robolectric.
- **Fuente de datos:** `MediaStoreScanner` lee los PDFs.
- **Coordinación:** `LibraryRepository` coordina la sincronización y las consultas.
- **Miniaturas:** `ThumbnailStore` las genera en disco con su propio `PdfRenderer`.
- **UI:** `LibraryViewModel` + `LibraryScreen` (Compose).
- **Dependencias:** una clase `PdfBibliotecaApp` crea las dependencias (inyección manual, sin frameworks).

**Tech Stack:** el de la Fase 1, más Room 2.6.1 (KSP 2.1.0-1.0.29) y Robolectric 4.14.1 para pruebas de DAO.

Spec: `docs/superpowers/specs/2026-12-06-pdf-biblioteca-design.md` (secciones 3.1, 4 y 5.2).

## Global Constraints

- Paquete `app.pdfbiblioteca`; el código nuevo va en `app.pdfbiblioteca.library`, salvo `PdfBibliotecaApp` (raíz) y `MainActivity`.
- `minSdk = 33`, `compileSdk = 35`, `targetSdk = 35`, JVM 17. Las versiones de la Fase 1 no se tocan. Las únicas dependencias nuevas permitidas son las de la Tarea 1.
- **Se compila en la PC.** Comando de verificación, desde Git Bash en la raíz del repo:
  `ANDROID_HOME='D:\Android\sdk' GRADLE_USER_HOME='D:\Android\gradle-home' /d/Android/gradle-8.11.1/bin/gradle testDebugUnitTest assembleRelease --console=plain`
  Debe terminar en `BUILD SUCCESSFUL`, con todas las pruebas en verde y sin warnings nuevos del compilador. Para iterar sirve `... gradle testDebugUnitTest --tests '<clase>' --console=plain`. Después de cada commit: `git push`.
- Nunca se tocan `keystore/`, `keystore.properties`, `local.properties` ni `.github/`.
- Todos los tiempos son **epoch millis** (MediaStore entrega segundos: se multiplica por 1000 al leer).
- Textos de UI en español.
- Las operaciones de disco y de base de datos nunca corren en el hilo principal.
- Las interfaces públicas del visor (`ViewerScreen(uri, onBack)`, `ViewerViewModel`, `PdfSession`, `RenderMath`, `SizedLruCache`) no cambian.
- Commits con formato `tipo: descripción`, terminados en una línea en blanco y luego `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.

## Estructura de archivos

```
gradle/libs.versions.toml                                   (modificar)
build.gradle.kts                                            (modificar: plugin ksp)
app/build.gradle.kts                                        (modificar)
app/src/main/AndroidManifest.xml                            (modificar)
app/src/main/java/app/pdfbiblioteca/PdfBibliotecaApp.kt     (crear)
app/src/main/java/app/pdfbiblioteca/MainActivity.kt         (modificar)
app/src/main/java/app/pdfbiblioteca/ui/HomeScreen.kt        (borrar)
app/src/main/java/app/pdfbiblioteca/library/
    FtsQuery.kt  LibrarySync.kt  Document.kt  DocumentDao.kt  LibraryDatabase.kt
    MediaStoreScanner.kt  LibraryPrefs.kt  LibraryRepository.kt
    Formatters.kt  ThumbnailStore.kt
    LibraryViewModel.kt  LibraryScreen.kt
app/src/test/java/app/pdfbiblioteca/library/
    FtsQueryTest.kt  LibrarySyncTest.kt  DocumentDaoTest.kt  FormattersTest.kt
```

---

### Tarea 1: Dependencias, `FtsQuery` y `LibrarySync` (lógica pura, TDD)

**Files:**
- Modify: `gradle/libs.versions.toml`, `build.gradle.kts`, `app/build.gradle.kts`
- Create: `library/Document.kt` (solo la data class, sin anotaciones de Room todavía; la Tarea 2 las agrega), `library/FtsQuery.kt`, `library/LibrarySync.kt`
- Test: `FtsQueryTest.kt`, `LibrarySyncTest.kt`

**Interfaces (Produces):**
- `object FtsQuery { fun build(text: String): String? }`
- `data class ScannedPdf(val path: String, val name: String, val sizeBytes: Long, val modifiedAt: Long, val addedAt: Long)`
- `data class SyncPlan(val inserts: List<Document>, val updates: List<Document>, val deleteIds: List<Long>) { val isEmpty: Boolean }`
- `object LibrarySync { fun plan(existing: List<Document>, scanned: List<ScannedPdf>, now: Long): SyncPlan }`
- `data class Document(id: Long = 0, path: String, name: String, sizeBytes: Long, modifiedAt: Long, addedAt: Long, firstSeenAt: Long, pageCount: Int? = null, lastPage: Int = 0, lastOpenedAt: Long? = null, favorite: Boolean = false)`

- [ ] **Paso 1: Dependencias**

En `gradle/libs.versions.toml` agregar:
```toml
# [versions]
ksp = "2.1.0-1.0.29"
room = "2.6.1"
robolectric = "4.14.1"
androidxTestCore = "1.6.1"

# [libraries]
androidx-room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
androidx-room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }
androidx-room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }
robolectric = { group = "org.robolectric", name = "robolectric", version.ref = "robolectric" }
androidx-test-core = { group = "androidx.test", name = "core", version.ref = "androidxTestCore" }

# [plugins]
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```
(Cada línea va en su sección existente. Si `2.1.0-1.0.29` no se resuelve, usa la última `2.1.0-1.0.x` disponible y anótalo en el reporte.)

En `build.gradle.kts` (raíz), dentro de `plugins { }`: `alias(libs.plugins.ksp) apply false`.

En `app/build.gradle.kts`:
- Plugin: `alias(libs.plugins.ksp)`.
- Dentro de `android { }`: `testOptions { unitTests.isIncludeAndroidResources = true }`.
- Dependencias:
  ```kotlin
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.test.core)
  ```
- Al final del archivo, para que Robolectric guarde sus descargas en D: y no en C: localmente:
  ```kotlin
  tasks.withType<Test>().configureEach {
      System.getenv("GRADLE_USER_HOME")?.let { systemProperty("maven.repo.local", "$it/m2") }
  }
  ```

- [ ] **Paso 2: Pruebas que fallan**

`app/src/test/java/app/pdfbiblioteca/library/FtsQueryTest.kt`:
```kotlin
package app.pdfbiblioteca.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FtsQueryTest {
    @Test fun vacioOSoloSimbolos_esNull() {
        assertNull(FtsQuery.build(""))
        assertNull(FtsQuery.build("   "))
        assertNull(FtsQuery.build("--_.."))
    }

    @Test fun cadaPalabraEsPrefijo() {
        assertEquals("factura* 2024*", FtsQuery.build("  Factura 2024 "))
    }

    @Test fun separaPorSimbolosYQuitaOperadores() {
        assertEquals("a* b*", FtsQuery.build("a-b"))
        assertEquals("x* or* y*", FtsQuery.build("\"x\" OR y"))
    }

    @Test fun conservaAcentos() {
        assertEquals("facturación*", FtsQuery.build("Facturación"))
    }
}
```

`app/src/test/java/app/pdfbiblioteca/library/LibrarySyncTest.kt`:
```kotlin
package app.pdfbiblioteca.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySyncTest {
    private val now = 1_000_000L

    private fun scanned(path: String, size: Long = 10, modified: Long = 5, added: Long = 3) =
        ScannedPdf(path = path, name = path.substringAfterLast('/'), sizeBytes = size, modifiedAt = modified, addedAt = added)

    private fun doc(id: Long, path: String, size: Long = 10, modified: Long = 5, pageCount: Int? = 4) =
        Document(id = id, path = path, name = path.substringAfterLast('/'), sizeBytes = size, modifiedAt = modified,
            addedAt = 3, firstSeenAt = 3, pageCount = pageCount)

    @Test fun primeraSincronizacion_firstSeenEsLaFechaDelArchivo() {
        val plan = LibrarySync.plan(emptyList(), listOf(scanned("/a/x.pdf", added = 42)), now)
        assertEquals(1, plan.inserts.size)
        assertEquals(42L, plan.inserts[0].firstSeenAt)
    }

    @Test fun sincronizacionPosterior_nuevoUsaAhora() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf")), listOf(scanned("/a/x.pdf"), scanned("/a/y.pdf")), now)
        assertEquals(listOf("/a/y.pdf"), plan.inserts.map { it.path })
        assertEquals(now, plan.inserts[0].firstSeenAt)
        assertTrue(plan.updates.isEmpty())
        assertTrue(plan.deleteIds.isEmpty())
    }

    @Test fun sinCambios_planVacio() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf")), listOf(scanned("/a/x.pdf")), now)
        assertTrue(plan.isEmpty)
    }

    @Test fun modificado_actualizaYReiniciaPaginas() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf")), listOf(scanned("/a/x.pdf", size = 99, modified = 6)), now)
        assertEquals(1, plan.updates.size)
        assertEquals(1L, plan.updates[0].id)
        assertEquals(99L, plan.updates[0].sizeBytes)
        assertNull(plan.updates[0].pageCount)
    }

    @Test fun soloCambiaTamano_conservaPaginas() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf")), listOf(scanned("/a/x.pdf", size = 99)), now)
        assertEquals(4, plan.updates[0].pageCount)
    }

    @Test fun desaparecido_seBorra() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf"), doc(2, "/a/y.pdf")), listOf(scanned("/a/x.pdf")), now)
        assertEquals(listOf(2L), plan.deleteIds)
    }

    @Test fun rutasDuplicadas_seInsertanUnaVez() {
        val plan = LibrarySync.plan(emptyList(), listOf(scanned("/a/x.pdf"), scanned("/a/x.pdf")), now)
        assertEquals(1, plan.inserts.size)
    }
}
```

- [ ] **Paso 3: Ejecutar y confirmar que fallan**

`... gradle testDebugUnitTest --tests 'app.pdfbiblioteca.library.*' --console=plain` → debe fallar la compilación con `Unresolved reference` (FtsQuery, LibrarySync, ScannedPdf, Document).

- [ ] **Paso 4: Implementar**

`library/Document.kt` (sin Room por ahora):
```kotlin
package app.pdfbiblioteca.library

data class Document(
    val id: Long = 0,
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val addedAt: Long,
    val firstSeenAt: Long,
    val pageCount: Int? = null,
    val lastPage: Int = 0,
    val lastOpenedAt: Long? = null,
    val favorite: Boolean = false,
)
```

`library/FtsQuery.kt`:
```kotlin
package app.pdfbiblioteca.library

/** Convierte lo que escribe el usuario en una consulta FTS4 segura: cada palabra como prefijo, en minúsculas (sin operadores). */
object FtsQuery {
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    fun build(text: String): String? {
        val tokens = text.lowercase().split(separators).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }
}
```

`library/LibrarySync.kt`:
```kotlin
package app.pdfbiblioteca.library

data class ScannedPdf(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val addedAt: Long,
)

data class SyncPlan(
    val inserts: List<Document>,
    val updates: List<Document>,
    val deleteIds: List<Long>,
) {
    val isEmpty: Boolean get() = inserts.isEmpty() && updates.isEmpty() && deleteIds.isEmpty()
}

/** Compara el índice guardado con lo que hay en el dispositivo. La identidad de un documento es su ruta. */
object LibrarySync {
    fun plan(existing: List<Document>, scanned: List<ScannedPdf>, now: Long): SyncPlan {
        val firstSync = existing.isEmpty()
        val byPath = existing.associateBy { it.path }
        val seen = HashSet<String>(scanned.size * 2)
        val inserts = ArrayList<Document>()
        val updates = ArrayList<Document>()
        for (s in scanned) {
            if (!seen.add(s.path)) continue
            val old = byPath[s.path]
            if (old == null) {
                inserts += Document(
                    path = s.path,
                    name = s.name,
                    sizeBytes = s.sizeBytes,
                    modifiedAt = s.modifiedAt,
                    addedAt = s.addedAt,
                    firstSeenAt = if (firstSync) s.addedAt else now,
                )
            } else if (old.name != s.name || old.sizeBytes != s.sizeBytes || old.modifiedAt != s.modifiedAt) {
                updates += old.copy(
                    name = s.name,
                    sizeBytes = s.sizeBytes,
                    modifiedAt = s.modifiedAt,
                    pageCount = if (old.modifiedAt != s.modifiedAt) null else old.pageCount,
                )
            }
        }
        val deleteIds = existing.filter { it.path !in seen }.map { it.id }
        return SyncPlan(inserts, updates, deleteIds)
    }
}
```

- [ ] **Paso 5: Verificar y commit**

Comando de verificación completo → BUILD SUCCESSFUL, con 21 pruebas (10 anteriores + 4 + 7).
```bash
git add -A && git commit -m "feat: dependencias Room/KSP/Robolectric, FtsQuery y LibrarySync" && git push
```

---

### Tarea 2: Room — entidad, FTS, DAO y base de datos (con pruebas Robolectric)

**Files:**
- Modify: `library/Document.kt` (agregar anotaciones de Room y `DocumentFts`)
- Create: `library/DocumentDao.kt`, `library/LibraryDatabase.kt`
- Test: `DocumentDaoTest.kt`

**Interfaces:**
- Consumes: `Document`, `SyncPlan`, `FtsQuery` (Tarea 1).
- Produces:
  - `abstract class DocumentDao` con:
    - `suspend fun all(): List<Document>`
    - `suspend fun applySync(plan: SyncPlan)`
    - `fun recents(): Flow<List<Document>>`
    - `fun newOnes(addedSince: Long, seenSince: Long): Flow<List<Document>>`
    - `fun allByName()`, `fun allByDate()`, `fun allBySize()`, todas `Flow<List<Document>>`
    - `fun search(match: String): Flow<List<Document>>`
    - `suspend fun markOpened(id: Long, at: Long)`
    - `suspend fun setPageCount(id: Long, count: Int)`
  - `abstract class LibraryDatabase : RoomDatabase` con `abstract fun documents(): DocumentDao` y `companion fun create(context: Context): LibraryDatabase`

- [ ] **Paso 1: Prueba que falla** — `app/src/test/java/app/pdfbiblioteca/library/DocumentDaoTest.kt`:

```kotlin
package app.pdfbiblioteca.library

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentDaoTest {
    private lateinit var db: LibraryDatabase
    private lateinit var dao: DocumentDao

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.documents()
    }

    @After fun tearDown() = db.close()

    private fun doc(name: String, added: Long = 0, firstSeen: Long = 0, size: Long = 1, modified: Long = 0) =
        Document(path = "/s/$name", name = name, sizeBytes = size, modifiedAt = modified, addedAt = added, firstSeenAt = firstSeen)

    private fun insert(vararg d: Document) = runBlocking { dao.applySync(SyncPlan(d.toList(), emptyList(), emptyList())) }

    @Test fun busqueda_prefijoSinAcentosYPorPalabra() = runBlocking {
        insert(doc("Facturación_2024.pdf"), doc("contrato alquiler.pdf"))
        assertEquals(listOf("Facturación_2024.pdf"), dao.search(FtsQuery.build("factu")!!).first().map { it.name })
        assertEquals(listOf("Facturación_2024.pdf"), dao.search(FtsQuery.build("facturacion 2024")!!).first().map { it.name })
        assertEquals(listOf("contrato alquiler.pdf"), dao.search(FtsQuery.build("alq")!!).first().map { it.name })
        assertTrue(dao.search(FtsQuery.build("zzz")!!).first().isEmpty())
    }

    @Test fun recientes_soloAbiertosYOrdenDescendente() = runBlocking {
        insert(doc("a.pdf"), doc("b.pdf"), doc("c.pdf"))
        val all = dao.all().associateBy { it.name }
        dao.markOpened(all.getValue("a.pdf").id, 100)
        dao.markOpened(all.getValue("c.pdf").id, 200)
        assertEquals(listOf("c.pdf", "a.pdf"), dao.recents().first().map { it.name })
    }

    @Test fun nuevos_porFechaDeLlegadaOPorPrimeraVez() = runBlocking {
        insert(
            doc("viejo.pdf", added = 10, firstSeen = 10),
            doc("reciente.pdf", added = 500, firstSeen = 500),
            doc("descubierto.pdf", added = 10, firstSeen = 900),
        )
        val names = dao.newOnes(addedSince = 400, seenSince = 800).first().map { it.name }.toSet()
        assertEquals(setOf("reciente.pdf", "descubierto.pdf"), names)
    }

    @Test fun ordenes() = runBlocking {
        insert(doc("b.pdf", size = 5, modified = 1), doc("A.pdf", size = 9, modified = 3), doc("c.pdf", size = 1, modified = 2))
        assertEquals(listOf("A.pdf", "b.pdf", "c.pdf"), dao.allByName().first().map { it.name })
        assertEquals(listOf("A.pdf", "c.pdf", "b.pdf"), dao.allByDate().first().map { it.name })
        assertEquals(listOf("A.pdf", "b.pdf", "c.pdf"), dao.allBySize().first().map { it.name })
    }

    @Test fun applySync_actualizaYBorraTambienEnLaBusqueda() = runBlocking {
        insert(doc("uno.pdf"), doc("dos.pdf"))
        val all = dao.all().associateBy { it.name }
        val renamed = all.getValue("uno.pdf").copy(name = "primero.pdf")
        dao.applySync(SyncPlan(emptyList(), listOf(renamed), listOf(all.getValue("dos.pdf").id)))
        assertEquals(listOf("primero.pdf"), dao.all().map { it.name })
        assertTrue(dao.search(FtsQuery.build("dos")!!).first().isEmpty())
        assertEquals(1, dao.search(FtsQuery.build("primero")!!).first().size)
    }

    @Test fun setPageCount() = runBlocking {
        insert(doc("a.pdf"))
        val id = dao.all().single().id
        dao.setPageCount(id, 12)
        assertEquals(12, dao.all().single().pageCount)
    }
}
```

- [ ] **Paso 2: Confirmar que falla** (falta compilar `DocumentDao` y `LibraryDatabase`).

- [ ] **Paso 3: Implementar**

`library/Document.kt` (reemplazo completo):
```kotlin
package app.pdfbiblioteca.library

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "documents", indices = [Index(value = ["path"], unique = true)])
data class Document(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val addedAt: Long,
    val firstSeenAt: Long,
    val pageCount: Int? = null,
    val lastPage: Int = 0,
    val lastOpenedAt: Long? = null,
    val favorite: Boolean = false,
)

/** Índice de texto completo sobre el nombre; Room lo mantiene sincronizado con `documents` mediante triggers. */
@Fts4(
    contentEntity = Document::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    tokenizerArgs = ["remove_diacritics=1"],
)
@Entity(tableName = "documents_fts")
data class DocumentFts(val name: String)
```

`library/DocumentDao.kt`:
```kotlin
package app.pdfbiblioteca.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class DocumentDao {

    @Query("SELECT * FROM documents")
    abstract suspend fun all(): List<Document>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertAll(docs: List<Document>)

    @Update
    protected abstract suspend fun updateAll(docs: List<Document>)

    @Query("DELETE FROM documents WHERE id IN (:ids)")
    protected abstract suspend fun deleteByIds(ids: List<Long>)

    /** Aplica un plan de sincronización en una sola transacción. Borra en bloques para no pasar el límite de variables de SQLite. */
    @Transaction
    open suspend fun applySync(plan: SyncPlan) {
        plan.deleteIds.chunked(500).forEach { deleteByIds(it) }
        if (plan.updates.isNotEmpty()) updateAll(plan.updates)
        if (plan.inserts.isNotEmpty()) insertAll(plan.inserts)
    }

    @Query("SELECT * FROM documents WHERE lastOpenedAt IS NOT NULL ORDER BY lastOpenedAt DESC LIMIT 100")
    abstract fun recents(): Flow<List<Document>>

    @Query("SELECT * FROM documents WHERE addedAt >= :addedSince OR firstSeenAt > :seenSince ORDER BY addedAt DESC")
    abstract fun newOnes(addedSince: Long, seenSince: Long): Flow<List<Document>>

    @Query("SELECT * FROM documents ORDER BY name COLLATE NOCASE ASC")
    abstract fun allByName(): Flow<List<Document>>

    @Query("SELECT * FROM documents ORDER BY modifiedAt DESC")
    abstract fun allByDate(): Flow<List<Document>>

    @Query("SELECT * FROM documents ORDER BY sizeBytes DESC")
    abstract fun allBySize(): Flow<List<Document>>

    @Query(
        "SELECT documents.* FROM documents JOIN documents_fts ON documents.id = documents_fts.rowid " +
            "WHERE documents_fts MATCH :match ORDER BY documents.name COLLATE NOCASE ASC"
    )
    abstract fun search(match: String): Flow<List<Document>>

    @Query("UPDATE documents SET lastOpenedAt = :at WHERE id = :id")
    abstract suspend fun markOpened(id: Long, at: Long)

    @Query("UPDATE documents SET pageCount = :count WHERE id = :id")
    abstract suspend fun setPageCount(id: Long, count: Int)
}
```

`library/LibraryDatabase.kt`:
```kotlin
package app.pdfbiblioteca.library

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Document::class, DocumentFts::class], version = 1, exportSchema = false)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun documents(): DocumentDao

    companion object {
        fun create(context: Context): LibraryDatabase =
            Room.databaseBuilder(context.applicationContext, LibraryDatabase::class.java, "library.db").build()
    }
}
```

Nota: si Robolectric se cuelga con `runBlocking` + Flows de Room, agrega `.setQueryExecutor { it.run() }` al builder **solo en la prueba** y documéntalo. Si un tokenizer o argumento FTS no está disponible en el SQLite de Robolectric, reporta NEEDS_CONTEXT con el error exacto en vez de cambiar el tokenizer.

- [ ] **Paso 4: Verificar y commit**

Verificación completa → BUILD SUCCESSFUL, con 27 pruebas. La primera ejecución de Robolectric descarga su runtime de Android (unos minutos).
```bash
git add -A && git commit -m "feat: base de datos Room de la biblioteca con búsqueda FTS" && git push
```

---

### Tarea 3: Escáner, preferencias, repositorio, `Application` y permiso

**Files:**
- Create: `library/MediaStoreScanner.kt`, `library/LibraryPrefs.kt`, `library/LibraryRepository.kt`, `PdfBibliotecaApp.kt`
- Modify: `AndroidManifest.xml`

**Interfaces:**
- Consumes: `DocumentDao`, `LibraryDatabase`, `LibrarySync`, `FtsQuery`, `ScannedPdf` (Tareas 1 y 2).
- Produces:
  - `class MediaStoreScanner(context) { fun scan(): List<ScannedPdf> }`
  - `class LibraryPrefs(context) { var newTabSeenAt: Long }`
  - `enum class SortOrder(val label: String) { Name("Nombre"), Date("Fecha"), Size("Tamaño") }`
  - `class LibraryRepository(context, db, prefs, scanner, clock: () -> Long = System::currentTimeMillis)` con:
    - `suspend fun sync()`
    - `fun changes(): Flow<Unit>`
    - `fun recents()`, `fun newOnes()`, `fun all(sort: SortOrder)`, `fun search(text: String)`, todas `Flow<List<Document>>`
    - `suspend fun markOpened(id: Long)`, `suspend fun setPageCount(id: Long, count: Int)`
    - `fun markNewTabSeen()`
  - `class PdfBibliotecaApp : Application` con `val library: LibraryRepository` y `val thumbnails: ThumbnailStore`. Este último se agrega en la Tarea 4; en esta tarea **solo `library`**.

- [ ] **Paso 1: `library/MediaStoreScanner.kt`**

```kotlin
package app.pdfbiblioteca.library

import android.content.Context
import android.provider.MediaStore
import java.io.File

/** Lee todos los PDFs del almacenamiento externo desde el índice de MediaStore (requiere "Acceso a todos los archivos"). */
class MediaStoreScanner(private val context: Context) {

    fun scan(): List<ScannedPdf> {
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DATE_ADDED,
        )
        val selection = "${MediaStore.Files.FileColumns.MIME_TYPE} = ? OR ${MediaStore.Files.FileColumns.DATA} LIKE ?"
        val args = arrayOf("application/pdf", "%.pdf")
        val out = ArrayList<ScannedPdf>()
        context.contentResolver.query(uri, projection, selection, args, null)?.use { c ->
            val iData = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
            val iName = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val iMod = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
            while (c.moveToNext()) {
                val path = c.getString(iData) ?: continue
                out += ScannedPdf(
                    path = path,
                    name = c.getString(iName) ?: File(path).name,
                    sizeBytes = c.getLong(iSize),
                    modifiedAt = c.getLong(iMod) * 1000,
                    addedAt = c.getLong(iAdded) * 1000,
                )
            }
        }
        return out
    }
}
```

- [ ] **Paso 2: `library/LibraryPrefs.kt`**

```kotlin
package app.pdfbiblioteca.library

import android.content.Context

class LibraryPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)

    /** Última vez que el usuario abrió la pestaña "Nuevos" (0 = nunca, antes de la primera sincronización). */
    var newTabSeenAt: Long
        get() = prefs.getLong(KEY_NEW_SEEN, 0L)
        set(value) = prefs.edit().putLong(KEY_NEW_SEEN, value).apply()

    private companion object {
        const val KEY_NEW_SEEN = "new_tab_seen_at"
    }
}
```

- [ ] **Paso 3: `library/LibraryRepository.kt`**

Reglas:
- "Nuevos" = `addedAt` dentro de los últimos 7 días **o** `firstSeenAt` > el valor de `newTabSeenAt` **leído al crear el repositorio**. Ese valor se congela durante la sesión para que la lista no se vacíe mientras el usuario la mira.
- Si ese valor es 0, se usa `Long.MAX_VALUE` (solo cuenta la regla de los 7 días).
- En la primera sincronización (índice vacío) con `newTabSeenAt == 0`, se guarda `newTabSeenAt = now`.

```kotlin
package app.pdfbiblioteca.library

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SortOrder(val label: String) { Name("Nombre"), Date("Fecha"), Size("Tamaño") }

class LibraryRepository(
    private val context: Context,
    db: LibraryDatabase,
    private val prefs: LibraryPrefs,
    private val scanner: MediaStoreScanner,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.documents()
    private val syncMutex = Mutex()
    private val seenSince: Long = prefs.newTabSeenAt.let { if (it == 0L) Long.MAX_VALUE else it }

    /** Compara MediaStore con el índice y aplica las diferencias. Seguro de llamar varias veces (se serializa). */
    suspend fun sync() = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val now = clock()
            val existing = dao.all()
            val plan = LibrarySync.plan(existing, scanner.scan(), now)
            if (existing.isEmpty() && prefs.newTabSeenAt == 0L) prefs.newTabSeenAt = now
            if (!plan.isEmpty) dao.applySync(plan)
        }
    }

    /** Emite cada vez que MediaStore informa un cambio en archivos externos. */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), true, observer,
        )
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }

    fun recents(): Flow<List<Document>> = dao.recents()

    fun newOnes(): Flow<List<Document>> = dao.newOnes(addedSince = clock() - SEVEN_DAYS, seenSince = seenSince)

    fun all(sort: SortOrder): Flow<List<Document>> = when (sort) {
        SortOrder.Name -> dao.allByName()
        SortOrder.Date -> dao.allByDate()
        SortOrder.Size -> dao.allBySize()
    }

    fun search(text: String): Flow<List<Document>> =
        FtsQuery.build(text)?.let { dao.search(it) } ?: flowOf(emptyList())

    suspend fun markOpened(id: Long) = dao.markOpened(id, clock())

    suspend fun setPageCount(id: Long, count: Int) = dao.setPageCount(id, count)

    /** Se guarda para la próxima sesión; la sesión actual sigue usando `seenSince`. */
    fun markNewTabSeen() {
        prefs.newTabSeenAt = clock()
    }

    private companion object {
        const val SEVEN_DAYS = 7L * 24 * 60 * 60 * 1000
    }
}
```

- [ ] **Paso 4: `PdfBibliotecaApp.kt`**

```kotlin
package app.pdfbiblioteca

import android.app.Application
import app.pdfbiblioteca.library.LibraryDatabase
import app.pdfbiblioteca.library.LibraryPrefs
import app.pdfbiblioteca.library.LibraryRepository
import app.pdfbiblioteca.library.MediaStoreScanner

class PdfBibliotecaApp : Application() {
    val library: LibraryRepository by lazy {
        LibraryRepository(this, LibraryDatabase.create(this), LibraryPrefs(this), MediaStoreScanner(this))
    }
}
```

- [ ] **Paso 5: Manifest**

- En `<manifest>` agrega `xmlns:tools="http://schemas.android.com/tools"`.
- Antes de `<application>`:
  ```xml
  <uses-permission
      android:name="android.permission.MANAGE_EXTERNAL_STORAGE"
      tools:ignore="ScopedStorage" />
  ```
- En `<application>` agrega `android:name=".PdfBibliotecaApp"`.

- [ ] **Paso 6: Verificar y commit**

Verificación completa → BUILD SUCCESSFUL, con 27 pruebas.
```bash
git add -A && git commit -m "feat: escáner MediaStore, repositorio de la biblioteca y permiso de archivos" && git push
```

---

### Tarea 4: `Formatters` (TDD) y `ThumbnailStore`

**Files:**
- Create: `library/Formatters.kt`, `library/ThumbnailStore.kt`
- Modify: `PdfBibliotecaApp.kt` (agregar `thumbnails`)
- Test: `FormattersTest.kt`

**Interfaces:**
- Consumes: `Document` (Tarea 2), `RenderMath.renderSize` y `SizedLruCache` (Fase 1).
- Produces:
  - `object Formatters { fun size(bytes: Long): String; fun date(epochMillis: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String; fun displayName(name: String): String }`
  - `class ThumbnailStore(context) { suspend fun load(doc: Document, widthPx: Int, onPageCount: suspend (Int) -> Unit): Bitmap? }`
  - `PdfBibliotecaApp.thumbnails: ThumbnailStore`

- [ ] **Paso 1: Prueba que falla** — `FormattersTest.kt`:

```kotlin
package app.pdfbiblioteca.library

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class FormattersTest {
    private val zone = ZoneOffset.UTC
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).toInstant(zone).toEpochMilli()

    @Test fun tamanos() {
        assertEquals("500 B", Formatters.size(500))
        assertEquals("2 KB", Formatters.size(2048))
        assertEquals("1,2 MB", Formatters.size(1_258_291))
        assertEquals("3,0 GB", Formatters.size(3L * 1024 * 1024 * 1024))
    }

    @Test fun fechas() {
        val now = at(2026, 12, 6, 15)
        assertEquals("Hoy", Formatters.date(at(2026, 12, 6, 1), now, zone))
        assertEquals("Ayer", Formatters.date(at(2026, 12, 5), now, zone))
        assertEquals("3 sep", Formatters.date(at(2026, 9, 3), now, zone))
        assertEquals("28 ene 2025", Formatters.date(at(2025, 1, 28), now, zone))
    }

    @Test fun nombreSinExtension() {
        assertEquals("Contrato", Formatters.displayName("Contrato.pdf"))
        assertEquals("Informe", Formatters.displayName("Informe.PDF"))
        assertEquals("notas.txt", Formatters.displayName("notas.txt"))
    }
}
```

- [ ] **Paso 2: Confirmar que falla.**

- [ ] **Paso 3: `library/Formatters.kt`**

```kotlin
package app.pdfbiblioteca.library

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

object Formatters {
    private val spanish: Locale = Locale.forLanguageTag("es")
    private val months = arrayOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024L * 1024 -> String.format(spanish, "%.0f KB", bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> String.format(spanish, "%.1f MB", bytes / (1024.0 * 1024))
        else -> String.format(spanish, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    }

    fun date(epochMillis: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when {
            d == today -> "Hoy"
            d == today.minusDays(1) -> "Ayer"
            d.year == today.year -> "${d.dayOfMonth} ${months[d.monthValue - 1]}"
            else -> "${d.dayOfMonth} ${months[d.monthValue - 1]} ${d.year}"
        }
    }

    fun displayName(name: String): String =
        if (name.endsWith(".pdf", ignoreCase = true)) name.dropLast(4) else name
}
```

- [ ] **Paso 4: `library/ThumbnailStore.kt`**

Reglas:
- Usa su propio `PdfRenderer` por miniatura, nunca el del visor. Corre con paralelismo 2.
- Guarda las miniaturas en `cacheDir/thumbs` como WEBP, primero en un archivo temporal que luego se renombra.
- Tiene un caché en memoria de 8 MB.
- Si el PDF no se puede abrir, devuelve `null` y la app no se cierra.
- Informa el número de páginas mediante `onPageCount` cuando difiere de `doc.pageCount`.

```kotlin
package app.pdfbiblioteca.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.pdfbiblioteca.viewer.RenderMath
import app.pdfbiblioteca.viewer.SizedLruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ThumbnailStore(context: Context) {
    private val dir = File(context.cacheDir, "thumbs").apply { mkdirs() }
    private val memory = SizedLruCache<String, Bitmap>(8L * 1024 * 1024) { it.allocationByteCount.toLong() }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher = Dispatchers.IO.limitedParallelism(2)

    suspend fun load(doc: Document, widthPx: Int, onPageCount: suspend (Int) -> Unit): Bitmap? {
        val key = "${doc.id}_${doc.modifiedAt}_$widthPx"
        memory.get(key)?.let { return it }
        val bitmap = withContext(dispatcher) {
            val file = File(dir, "$key.webp")
            if (file.exists()) {
                BitmapFactory.decodeFile(file.path)
            } else {
                render(doc, widthPx, onPageCount)?.also { save(it, file) }
            }
        }
        if (bitmap != null) memory.put(key, bitmap)
        return bitmap
    }

    private suspend fun render(doc: Document, widthPx: Int, onPageCount: suspend (Int) -> Unit): Bitmap? {
        try {
            ParcelFileDescriptor.open(File(doc.path), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    val count = renderer.pageCount
                    if (count == 0) return null
                    if (doc.pageCount != count) onPageCount(count)
                    renderer.openPage(0).use { page ->
                        val rs = RenderMath.renderSize(page.width, page.height, widthPx)
                        val bmp = Bitmap.createBitmap(rs.width, rs.height, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        return bmp
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
    }

    private fun save(bitmap: Bitmap, file: File) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, it) }
            tmp.renameTo(file)
        }
    }
}
```

`PdfBibliotecaApp.kt`: agrega `val thumbnails: ThumbnailStore by lazy { ThumbnailStore(this) }` (con su import).

- [ ] **Paso 5: Verificar y commit**

Verificación completa → BUILD SUCCESSFUL, con 30 pruebas.
```bash
git add -A && git commit -m "feat: formato de tamaños y fechas, y miniaturas en caché" && git push
```

---

### Tarea 5: `LibraryViewModel`, `LibraryScreen` y conexión con `MainActivity`

**Files:**
- Create: `library/LibraryViewModel.kt`, `library/LibraryScreen.kt`
- Modify: `MainActivity.kt`
- Delete: `ui/HomeScreen.kt`

**Interfaces:**
- Consumes: `PdfBibliotecaApp.library` / `.thumbnails`, `LibraryRepository`, `SortOrder`, `Document`, `Formatters`, `ThumbnailStore`.
- Produces: `@Composable fun LibraryScreen(onOpenDocument: (Uri) -> Unit, onOpenPicked: (Uri) -> Unit)`.

- [ ] **Paso 1: `library/LibraryViewModel.kt`**

```kotlin
package app.pdfbiblioteca.library

import android.app.Application
import android.graphics.Bitmap
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pdfbiblioteca.PdfBibliotecaApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) { Recent("Recientes"), New("Nuevos"), All("Todos") }

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as PdfBibliotecaApp).library
    private val thumbnails = app.thumbnails

    private val _hasPermission = MutableStateFlow(Environment.isExternalStorageManager())
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    private val _tab = MutableStateFlow(LibraryTab.Recent)
    val tab: StateFlow<LibraryTab> = _tab.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _sort = MutableStateFlow(SortOrder.Name)
    val sort: StateFlow<SortOrder> = _sort.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /** null = cargando. */
    val documents: StateFlow<List<Document>?> =
        combine(_hasPermission, _tab, _query, _sort) { perm, tab, q, sort -> Quad(perm, tab, q, sort) }
            .flatMapLatest { (perm, tab, q, sort) ->
                when {
                    !perm -> flowOf(emptyList())
                    q.isNotBlank() -> repo.search(q)
                    tab == LibraryTab.Recent -> repo.recents()
                    tab == LibraryTab.New -> repo.newOnes()
                    else -> repo.all(sort)
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            _hasPermission.collectLatest { granted ->
                if (granted) {
                    sync()
                    repo.changes().debounce(2_000).collect { sync() }
                }
            }
        }
    }

    /** Llamar en cada ON_RESUME: detecta si el permiso cambió y resincroniza lo ocurrido mientras la app no estaba visible. */
    fun onResume() {
        val granted = Environment.isExternalStorageManager()
        if (granted && _hasPermission.value) viewModelScope.launch { sync() }
        _hasPermission.value = granted
    }

    fun selectTab(tab: LibraryTab) {
        _tab.value = tab
        if (tab == LibraryTab.New) repo.markNewTabSeen()
    }

    fun setQuery(text: String) { _query.value = text }

    fun setSort(order: SortOrder) { _sort.value = order }

    fun opened(doc: Document) {
        viewModelScope.launch { repo.markOpened(doc.id) }
    }

    suspend fun thumbnail(doc: Document, widthPx: Int): Bitmap? =
        thumbnails.load(doc, widthPx) { count -> repo.setPageCount(doc.id, count) }

    private suspend fun sync() {
        _syncing.value = true
        try {
            repo.sync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Si falla (p. ej. MediaStore no disponible), se conserva el índice actual y se reintenta en el próximo cambio o al volver.
        } finally {
            _syncing.value = false
        }
    }

    private data class Quad(val perm: Boolean, val tab: LibraryTab, val q: String, val sort: SortOrder)
}
```

- [ ] **Paso 2: `library/LibraryScreen.kt`**

Diseño:
- **Sin permiso:** una pantalla explicativa con dos botones, "Conceder acceso" (abre el ajuste del sistema para esta app; si falla, abre el ajuste general) y "Abrir un PDF suelto" (selector de archivos).
- **Con permiso:**
  - Arriba, un campo de búsqueda y un menú ⋮ con "Ordenar por: Nombre / Fecha / Tamaño" (con ✓ en la opción activa; aplica a "Todos") y "Abrir un archivo…".
  - Debajo, las pestañas, ocultas mientras hay texto de búsqueda, y una barra de progreso fina mientras sincroniza.
  - Luego la lista.
- **Cada fila:** miniatura de 48×64 dp, nombre sin extensión (máximo 2 líneas) y debajo "tamaño · fecha · N págs".
- **Estados vacíos** con un texto claro según el caso. En Recientes vacío se muestra además el botón "Ver todos".

```kotlin
package app.pdfbiblioteca.library

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File

@Composable
fun LibraryScreen(onOpenDocument: (Uri) -> Unit, onOpenPicked: (Uri) -> Unit) {
    val vm: LibraryViewModel = viewModel()
    LifecycleResumeEffect(Unit) {
        vm.onResume()
        onPauseOrDispose { }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenPicked(uri)
    }
    val pickFile = { picker.launch(arrayOf("application/pdf")) }
    val hasPermission by vm.hasPermission.collectAsStateWithLifecycle()

    if (!hasPermission) {
        PermissionRequest(onPick = pickFile)
    } else {
        LibraryContent(
            vm = vm,
            onOpen = { doc ->
                vm.opened(doc)
                onOpenDocument(Uri.fromFile(File(doc.path)))
            },
            onPick = pickFile,
        )
    }
}

@Composable
private fun PermissionRequest(onPick: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Tu biblioteca de PDFs", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        Text(
            "Para mostrar todos los PDFs de tu teléfono y luego poder renombrarlos u organizarlos, " +
                "PDF Biblioteca necesita el permiso \"Acceso a todos los archivos\". Tus archivos no salen del teléfono.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = {
            val specific = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { context.startActivity(specific) }.onFailure {
                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            }
        }) { Text("Conceder acceso") }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onPick) { Text("Abrir un PDF suelto") }
    }
}

@Composable
private fun LibraryContent(vm: LibraryViewModel, onOpen: (Document) -> Unit, onPick: () -> Unit) {
    val tab by vm.tab.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val docs by vm.documents.collectAsStateWithLifecycle()
    val now = remember(docs) { System.currentTimeMillis() }

    Scaffold(
        topBar = {
            Column(Modifier.statusBarsPadding()) {
                Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = vm::setQuery,
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Buscar PDFs") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { vm.setQuery("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Borrar búsqueda")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                    )
                    LibraryMenu(sort = sort, onSort = vm::setSort, onPick = onPick)
                }
                if (query.isBlank()) {
                    PrimaryTabRow(selectedTabIndex = tab.ordinal) {
                        LibraryTab.entries.forEach { t ->
                            Tab(selected = t == tab, onClick = { vm.selectTab(t) }, text = { Text(t.label) })
                        }
                    }
                }
                if (syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
    ) { padding ->
        val list = docs
        when {
            list == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            list.isEmpty() -> EmptyState(
                modifier = Modifier.padding(padding),
                text = when {
                    query.isNotBlank() -> "No hay PDFs que coincidan con \"$query\"."
                    tab == LibraryTab.Recent -> "Aún no has abierto ningún PDF."
                    tab == LibraryTab.New -> "No hay PDFs nuevos en los últimos 7 días."
                    syncing -> "Buscando PDFs en el teléfono…"
                    else -> "No se encontraron PDFs en el teléfono."
                },
                action = if (query.isBlank() && tab == LibraryTab.Recent) ("Ver todos" to { vm.selectTab(LibraryTab.All) }) else null,
            )
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                items(list, key = { it.id }) { doc ->
                    DocumentRow(doc = doc, now = now, vm = vm, onClick = { onOpen(doc) })
                    HorizontalDivider(Modifier.padding(start = 76.dp))
                }
            }
        }
    }
}

@Composable
private fun LibraryMenu(sort: SortOrder, onSort: (SortOrder) -> Unit, onPick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Más opciones") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text("Ordenar por ${order.label.lowercase()}") },
                    leadingIcon = { if (order == sort) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        onSort(order)
                        open = false
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Abrir un archivo…") }, onClick = {
                open = false
                onPick()
            })
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier, text: String, action: Pair<String, () -> Unit>?) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = action.second) { Text(action.first) }
        }
    }
}

@Composable
private fun DocumentRow(doc: Document, now: Long, vm: LibraryViewModel, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(doc, vm)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                Formatters.displayName(doc.name),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    Formatters.size(doc.sizeBytes),
                    Formatters.date(doc.modifiedAt, now),
                    doc.pageCount?.let { "$it págs" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Thumbnail(doc: Document, vm: LibraryViewModel) {
    val widthPx = with(LocalDensity.current) { 48.dp.roundToPx() }
    val bitmap by produceState<Bitmap?>(initialValue = null, doc.id, doc.modifiedAt) {
        value = vm.thumbnail(doc, widthPx)
    }
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .size(width = 48.dp, height = 64.dp)
            .clip(shape)
            .background(Color.White)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let { bmp ->
            val image = remember(bmp) { bmp.asImageBitmap() }
            Image(image, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}
```

Si `Icons.Default.*` no compila porque falta `material-icons-core`, agrega `implementation("androidx.compose.material:material-icons-core")`, versión tomada del BOM (vía `libs.versions.toml`), y documéntalo. No uses `material-icons-extended`.

- [ ] **Paso 3: `MainActivity.kt`**

- Reemplaza `import app.pdfbiblioteca.ui.HomeScreen` por `import app.pdfbiblioteca.library.LibraryScreen`.
- Reemplaza el bloque `HomeScreen(onOpen = { picked -> ... })` por:
  ```kotlin
  LibraryScreen(
      onOpenDocument = { uri ->
          openedFromOtherApp = false
          openUri = uri
      },
      onOpenPicked = { picked ->
          runCatching {
              contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
          openedFromOtherApp = false
          openUri = picked
      },
  )
  ```
- Borra `app/src/main/java/app/pdfbiblioteca/ui/HomeScreen.kt`.

- [ ] **Paso 4: Verificar y commit**

Verificación completa → BUILD SUCCESSFUL, con 30 pruebas y sin warnings nuevos.
```bash
git add -A && git commit -m "feat: pantalla de biblioteca con pestañas, búsqueda, orden y miniaturas" && git push
```

- [ ] **Paso 5: Prueba manual en el dispositivo (la hace el usuario)**

1. Al actualizar la app aparece "Tu biblioteca de PDFs". "Conceder acceso" lleva al ajuste del sistema; al activarlo y volver, la biblioteca se llena.
2. "Todos" muestra los PDFs del teléfono (Descargas, WhatsApp, Documentos…) con miniatura, tamaño, fecha y páginas.
3. La búsqueda filtra mientras escribes, sin importar mayúsculas ni tildes ("facturacion" encuentra "Facturación").
4. ⋮ → Ordenar por nombre / fecha / tamaño cambia el orden de "Todos".
5. Tocar un PDF lo abre; Atrás vuelve a la biblioteca y el PDF aparece en "Recientes".
6. Descargar un PDF nuevo (por ejemplo por WhatsApp) con la app abierta: aparece en "Nuevos" y en "Todos" en pocos segundos.
7. Borrar un PDF desde la app Archivos y volver: desaparece de la biblioteca.
8. Abrir la app con muchos PDFs: la lista aparece al instante en las aperturas siguientes.

## Fuera de alcance de la Fase 2

- Indexar PDFs abiertos con "Abrir con" (llegan como URIs `content:` sin ruta).
- Favoritos y colecciones (Fase 4).
- Recordar la página (Fase 3).
