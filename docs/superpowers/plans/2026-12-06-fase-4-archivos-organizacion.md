# Fase 4 — Archivos y organización: Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Desde la biblioteca se pueden manejar los PDFs como archivos y organizarlos:
- **Selección:** mantener presionado selecciona uno o varios PDFs. Las acciones son compartir, favorito, borrar, renombrar, mover a…, copiar a…, duplicar y agregar a colección.
- **Borrar:** usa la papelera de Android (el sistema pide confirmación y el archivo se puede recuperar unos 30 días).
- **Organizar:** favoritos y colecciones (carpetas virtuales que no mueven archivos), en un menú lateral.
- **Visor:** el menú ⋮ gana "Compartir" e "Información".
- **Robustez:** renombrar o mover conserva la página recordada, el favorito y las colecciones. Ninguna operación deja un archivo a medias.

**Architecture:**
- **Datos (Room v2):**
  - tablas `collections` y `document_collections`, con migración 1→2 probada;
  - el DAO gana favoritos, cambio de ruta y borrado por id;
  - `LibrarySync` deja de borrar un documento cuyo archivo existe aunque MediaStore todavía no lo liste (pasa justo después de renombrar o mover).
- **Archivos (paquete nuevo `app.pdfbiblioteca.files`):**
  - `FileNames` y `FileOps`: lógica pura sobre `java.io.File`, probada en la JVM;
  - `FileActions`: coordina disco + Room + MediaStore + aviso al visor;
  - `TrashRequest`: papelera vía MediaStore;
  - `ShareIntents`: FileProvider.
- **UI:**
  - modo selección y diálogos;
  - selector de carpetas propio (con "Acceso a todos los archivos" se navega el almacenamiento directo);
  - menú lateral con Biblioteca / Favoritos / Colecciones.

**Tech Stack:** el de las fases anteriores, más `androidx.room:room-testing:2.6.1` (solo para pruebas).

Spec: `docs/superpowers/specs/2026-12-06-pdf-biblioteca-design.md` (secciones 3.1, 3.3, 4 y 5.4).

## Global Constraints

- Paquete `app.pdfbiblioteca`. Código nuevo de archivos en `app.pdfbiblioteca.files`; datos en `app.pdfbiblioteca.library`; visor en `app.pdfbiblioteca.viewer`.
- `minSdk = 33`, `compileSdk = 35`, `targetSdk = 35`, JVM 17. Versiones existentes sin cambios. La única dependencia nueva permitida es `testImplementation("androidx.room:room-testing:2.6.1")` (Tarea 1).
- **Se compila en la PC.** Comando de verificación, desde Git Bash en la raíz del repo:
  `ANDROID_HOME='D:\Android\sdk' GRADLE_USER_HOME='D:\Android\gradle-home' /d/Android/gradle-8.11.1/bin/gradle testDebugUnitTest assembleRelease --console=plain`
  Debe terminar en `BUILD SUCCESSFUL`, con todas las pruebas en verde y sin warnings nuevos del compilador. El conteo de pruebas se toma sumando `tests=` en `app/build/test-results/testDebugUnitTest/*.xml`. El orquestador hace `git push`; los implementadores solo hacen commit.
- Nunca se tocan `keystore/`, `keystore.properties`, `local.properties` ni `.github/`.
- Tiempos en epoch millis. Páginas base 0 en código.
- Textos de UI en español.
- Disco, base de datos y MediaStore nunca en el hilo principal.
- Una operación sobre un archivo **no deja cambios a medias**: copia a un temporal y luego `rename`. Si algo falla, se borra el temporal y el original queda intacto.
- La identidad de un documento es su ruta. Cuando **la app** renombra o mueve un archivo, actualiza la ruta de la fila existente (mismo `id`): se conservan `lastPage`, `lastOpenedAt`, `favorite` y las colecciones.
- Después de tocar archivos: se avisa a MediaStore (`MediaScannerConnection.scanFile` con rutas viejas y nuevas) y al visor (`PdfBibliotecaApp.fileEvents`), para que suelte el documento estacionado si su ruta cambió o desapareció.
- Solo íconos de `Icons.Default` / `Icons.AutoMirrored` del set básico de Material3 (sin `material-icons-extended`). Disponibles y útiles: `Favorite`, `FavoriteBorder`, `Delete`, `Edit`, `Share`, `Menu`, `Add`, `Info`, `Close`, `Check`, `MoreVert`, `Search`, `ArrowBack` (AutoMirrored), `KeyboardArrowUp`/`Down`, `List`.
- Commits con formato `tipo: descripción`, terminados en una línea en blanco y luego `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.

## Estructura de archivos

```
gradle/libs.versions.toml, app/build.gradle.kts                    (modificar, T1)
app/schemas/app.pdfbiblioteca.library.LibraryDatabase/2.json       (generado, T1)
app/src/main/AndroidManifest.xml                                   (modificar, T2: FileProvider)
app/src/main/res/xml/file_paths.xml                                (crear, T2)
app/src/main/java/app/pdfbiblioteca/PdfBibliotecaApp.kt            (modificar, T1/T2)
app/src/main/java/app/pdfbiblioteca/library/
    Collections.kt (crear, T1)  CollectionDao.kt (crear, T1)
    Document.kt  DocumentDao.kt  LibraryDatabase.kt  LibrarySync.kt  LibraryRepository.kt (modificar, T1)
    LibraryViewModel.kt  LibraryScreen.kt                          (modificar, T3/T4)
    SelectionBar.kt  FileDialogs.kt  FolderPicker.kt               (crear, T3)
    LibraryDrawer.kt                                               (crear, T4)
app/src/main/java/app/pdfbiblioteca/files/
    FileNames.kt  FileOps.kt  FileActions.kt  TrashRequest.kt  ShareIntents.kt (crear, T2)
app/src/main/java/app/pdfbiblioteca/viewer/ViewerViewModel.kt  ViewerScreen.kt  ParkingSlot.kt (modificar, T5)
app/src/test/java/app/pdfbiblioteca/library/CollectionDaoTest.kt  MigrationTest.kt (crear, T1)
app/src/test/java/app/pdfbiblioteca/library/DocumentDaoTest.kt  LibrarySyncTest.kt (modificar, T1)
app/src/test/java/app/pdfbiblioteca/files/FileNamesTest.kt  FileOpsTest.kt (crear, T2)
```

Conteo de pruebas esperado: hoy 45 → T1: 54 → T2: 65 → T3: 65 → T4: 65 → T5: 66.

---

### Tarea 1: Datos — colecciones, favoritos, cambio de ruta, migración 1→2 y sincronización con `exists`

**Files:**
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts`
- Create: `app/src/main/java/app/pdfbiblioteca/library/Collections.kt`, `CollectionDao.kt`
- Modify: `DocumentDao.kt`, `LibraryDatabase.kt`, `LibrarySync.kt`, `LibraryRepository.kt`
- Test: `CollectionDaoTest.kt`, `MigrationTest.kt` (crear); `DocumentDaoTest.kt`, `LibrarySyncTest.kt` (agregar)

**Interfaces:**
- Produces:
  - `DocCollection`, `DocumentCollection`, `CollectionWithCount(id: Long, name: String, count: Int)`.
  - `CollectionDao`: `all(): Flow<List<CollectionWithCount>>`, `create(name, now): Long`, `rename(id, name)`, `delete(id)`, `add(collectionId, ids)`, `remove(collectionId, ids)`, `documents(collectionId): Flow<List<Document>>`.
  - `DocumentDao`: `favorites(): Flow<List<Document>>`, `setFavorite(ids, value)`, `movePath(id, path, name)`, `insert(doc): Long`, `deleteAll(ids)`.
  - `LibrarySync.plan(existing, scanned, now, exists: ((String) -> Boolean)? = null)` (null = comportamiento de hoy, sin revisar el disco).
  - `LibraryDatabase` versión 2 con `MIGRATION_1_2` y `collections()`.
  - `LibraryRepository`: `favorites()`, `setFavorite(ids, value)`, `collections()`, `createCollection(name): Long`, `renameCollection(id, name)`, `deleteCollection(id)`, `addToCollection(collectionId, ids)`, `removeFromCollection(collectionId, ids)`, `collectionDocuments(id)`, y `dao`/`collectionsDao` internos para `FileActions` (ver T2: `internal val documentsDao`).

- [ ] **Paso 1: dependencias y assets de esquema para pruebas.**
  - En `libs.versions.toml`: `androidx-room-testing = { group = "androidx.room", name = "room-testing", version.ref = "room" }`.
  - En `app/build.gradle.kts`: `testImplementation(libs.androidx.room.testing)`.
  - Dentro de `android { }`: `sourceSets { getByName("debug").assets.srcDir("$projectDir/schemas") }`. Va en `debug` y no en `test` porque `MigrationTestHelper` lee los esquemas de los assets de la app, y con Robolectric esos son los assets fusionados de la variante (las pruebas corren sobre `debug`). El APK release no los incluye.

- [ ] **Paso 2: entidades.** Crear `library/Collections.kt`:

```kotlin
package app.pdfbiblioteca.library

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Carpeta virtual: agrupa documentos sin mover archivos. */
@Entity(tableName = "collections")
data class DocCollection(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "document_collections",
    primaryKeys = ["documentId", "collectionId"],
    foreignKeys = [
        ForeignKey(entity = Document::class, parentColumns = ["id"], childColumns = ["documentId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = DocCollection::class, parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("collectionId")],
)
data class DocumentCollection(val documentId: Long, val collectionId: Long)

data class CollectionWithCount(val id: Long, val name: String, val count: Int)
```

- [ ] **Paso 3: pruebas que fallan.** Crear `CollectionDaoTest.kt` (Robolectric, `@Config(sdk = [34])`, mismo `setUp` en memoria que `DocumentDaoTest`, con `dao = db.documents()` y `cols = db.collections()`):

```kotlin
    @Test fun coleccion_crearAgregarContarYListar() = runBlocking {
        insert(doc("b.pdf"), doc("a.pdf"), doc("c.pdf"))
        val ids = dao.all().associate { it.name to it.id }
        val c = cols.create("Trabajo", now = 1)
        cols.add(c, listOf(ids.getValue("b.pdf"), ids.getValue("a.pdf")))
        cols.add(c, listOf(ids.getValue("a.pdf"))) // repetido: se ignora
        assertEquals(listOf(CollectionWithCount(c, "Trabajo", 2)), cols.all().first())
        assertEquals(listOf("a.pdf", "b.pdf"), cols.documents(c).first().map { it.name })
    }

    @Test fun coleccion_quitarRenombrarYBorrarNoBorraDocumentos() = runBlocking {
        insert(doc("a.pdf"))
        val id = dao.all().single().id
        val c = cols.create("X", now = 1)
        cols.add(c, listOf(id))
        cols.remove(c, listOf(id))
        assertEquals(0, cols.all().first().single().count)
        cols.rename(c, "Y")
        assertEquals("Y", cols.all().first().single().name)
        cols.delete(c)
        assertTrue(cols.all().first().isEmpty())
        assertEquals(1, dao.all().size)
    }

    @Test fun borrarDocumento_loSacaDeLasColecciones() = runBlocking {
        insert(doc("a.pdf"), doc("b.pdf"))
        val ids = dao.all().associate { it.name to it.id }
        val c = cols.create("X", now = 1)
        cols.add(c, ids.values.toList())
        dao.deleteAll(listOf(ids.getValue("a.pdf")))
        assertEquals(listOf("b.pdf"), cols.documents(c).first().map { it.name })
    }
```

  En `DocumentDaoTest.kt` agregar:

```kotlin
    @Test fun favoritos_marcarYListar() = runBlocking {
        insert(doc("b.pdf"), doc("a.pdf"), doc("c.pdf"))
        val ids = dao.all().associate { it.name to it.id }
        dao.setFavorite(listOf(ids.getValue("c.pdf"), ids.getValue("a.pdf")), true)
        assertEquals(listOf("a.pdf", "c.pdf"), dao.favorites().first().map { it.name })
        dao.setFavorite(listOf(ids.getValue("a.pdf")), false)
        assertEquals(listOf("c.pdf"), dao.favorites().first().map { it.name })
    }

    @Test fun movePath_conservaDatosYReemplazaFilaVieja() = runBlocking {
        insert(doc("a.pdf"), doc("b.pdf"))
        val a = dao.byPath("/s/a.pdf")!!
        dao.setLastPage(a.id, 9)
        dao.setFavorite(listOf(a.id), true)
        // Ya había una fila (vieja) en la ruta destino: se reemplaza por la del documento movido.
        dao.movePath(a.id, "/s/b.pdf", "b.pdf")
        val all = dao.all()
        assertEquals(1, all.size)
        assertEquals(a.id, all.single().id)
        assertEquals(9, all.single().lastPage)
        assertTrue(all.single().favorite)
        assertEquals(listOf("b.pdf"), dao.search(FtsQuery.build("b")!!).first().map { it.name })
    }
```

  En `LibrarySyncTest.kt` agregar:

```kotlin
    @Test fun archivoQueExisteAunqueMediaStoreNoLoListe_seConserva() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/movido.pdf")), emptyList(), now, exists = { it == "/a/movido.pdf" })
        assertTrue(plan.deleteIds.isEmpty())
    }

    @Test fun listadoPeroInexistente_noSeAgregaYSeBorraSiEstaba() {
        val plan = LibrarySync.plan(
            listOf(doc(1, "/a/viejo.pdf")),
            listOf(scanned("/a/viejo.pdf"), scanned("/a/fantasma.pdf")),
            now,
            exists = { false },
        )
        assertTrue(plan.inserts.isEmpty())
        assertEquals(listOf(1L), plan.deleteIds)
    }
```

  Y crear `MigrationTest.kt`:

```kotlin
package app.pdfbiblioteca.library

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LibraryDatabase::class.java)

    @Test fun migra1a2_conservaDocumentosYCreaColecciones() {
        helper.createDatabase("m.db", 1).use { db ->
            db.execSQL(
                "INSERT INTO documents (id, path, name, sizeBytes, modifiedAt, addedAt, firstSeenAt, lastPage, favorite) " +
                    "VALUES (7, '/s/a.pdf', 'a.pdf', 1, 2, 3, 3, 5, 1)"
            )
        }
        helper.runMigrationsAndValidate("m.db", 2, true, LibraryDatabase.MIGRATION_1_2).use { db ->
            db.query("SELECT lastPage, favorite FROM documents WHERE id = 7").use { c ->
                c.moveToFirst()
                assertEquals(5, c.getInt(0))
                assertEquals(1, c.getInt(1))
            }
            db.execSQL("INSERT INTO collections (id, name, createdAt) VALUES (1, 'X', 0)")
            db.execSQL("INSERT INTO document_collections (documentId, collectionId) VALUES (7, 1)")
        }
    }
}
```

  Y en `CollectionDaoTest`, una cuarta prueba:

```kotlin
    @Test fun coleccion_nuevaEstaVacia() = runBlocking {
        val c = cols.create("Vacía", now = 1)
        assertTrue(cols.documents(c).first().isEmpty())
        assertEquals(0, cols.all().first().single().count)
    }
```

  Correr las clases nuevas: fallan por símbolos sin resolver. Son 9 pruebas nuevas (4 + 2 + 2 + 1): total **54**.

- [ ] **Paso 4: `CollectionDao`.**

```kotlin
package app.pdfbiblioteca.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
abstract class CollectionDao {

    @Query(
        "SELECT c.id AS id, c.name AS name, COUNT(dc.documentId) AS count FROM collections c " +
            "LEFT JOIN document_collections dc ON dc.collectionId = c.id GROUP BY c.id ORDER BY c.name COLLATE NOCASE ASC"
    )
    abstract fun all(): Flow<List<CollectionWithCount>>

    @Insert
    protected abstract suspend fun insert(c: DocCollection): Long

    suspend fun create(name: String, now: Long): Long = insert(DocCollection(name = name, createdAt = now))

    @Query("UPDATE collections SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String)

    /** Borra solo la agrupación; los documentos quedan. */
    @Query("DELETE FROM collections WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertLinks(links: List<DocumentCollection>)

    suspend fun add(collectionId: Long, ids: List<Long>) = insertLinks(ids.map { DocumentCollection(it, collectionId) })

    @Query("DELETE FROM document_collections WHERE collectionId = :collectionId AND documentId IN (:ids)")
    abstract suspend fun remove(collectionId: Long, ids: List<Long>)

    @Query(
        "SELECT d.* FROM documents d JOIN document_collections dc ON dc.documentId = d.id " +
            "WHERE dc.collectionId = :collectionId ORDER BY d.name COLLATE NOCASE ASC"
    )
    abstract fun documents(collectionId: Long): Flow<List<Document>>
}
```

- [ ] **Paso 5: `DocumentDao`.** Agregar:

```kotlin
    @Query("SELECT * FROM documents WHERE favorite = 1 ORDER BY name COLLATE NOCASE ASC")
    abstract fun favorites(): Flow<List<Document>>

    @Query("UPDATE documents SET favorite = :value WHERE id IN (:ids)")
    abstract suspend fun setFavorite(ids: List<Long>, value: Boolean)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(doc: Document): Long

    @Query("DELETE FROM documents WHERE path = :path AND id != :keepId")
    protected abstract suspend fun deleteOtherAtPath(path: String, keepId: Long)

    @Query("UPDATE documents SET path = :path, name = :name WHERE id = :id")
    protected abstract suspend fun updatePath(id: Long, path: String, name: String)

    /** Cambia la ruta conservando la fila (página, favorito, colecciones). Una fila vieja en la ruta destino se descarta. */
    @Transaction
    open suspend fun movePath(id: Long, path: String, name: String) {
        deleteOtherAtPath(path, id)
        updatePath(id, path, name)
    }

    @Transaction
    open suspend fun deleteAll(ids: List<Long>) {
        ids.chunked(500).forEach { deleteByIds(it) }
    }
```

- [ ] **Paso 6: `LibrarySync` con `exists`.** Cambiar la firma a `fun plan(existing: List<Document>, scanned: List<ScannedPdf>, now: Long, exists: ((String) -> Boolean)? = null): SyncPlan` y:
  - Al recorrer `scanned`, **solo para rutas que no están en `existing`** (serían inserciones): si `exists != null && !exists(s.path)`, se salta la entrada (`continue`) antes de agregarla a `seen`. Así el disco se consulta solo para lo nuevo, no para miles de PDFs ya indexados.
  - `deleteIds = existing.filter { it.path !in seen && (exists == null || !exists(it.path)) }.map { it.id }`.
  - Con `exists == null` el resultado es idéntico al de hoy (las pruebas existentes no cambian).
  - Actualizar el KDoc: "Un documento se borra solo si MediaStore no lo lista y su archivo no existe (cubre la ventana entre renombrar/mover y el re-escaneo de MediaStore)."
  - En `LibraryRepository.sync()` pasar `exists = { File(it).exists() }`, que ya corre en `Dispatchers.IO`.

- [ ] **Paso 7: base de datos v2.** En `LibraryDatabase.kt`:
  - `@Database(entities = [Document::class, DocumentFts::class, DocCollection::class, DocumentCollection::class], version = 2, exportSchema = true)`.
  - `abstract fun collections(): CollectionDao`.
  - `.addMigrations(MIGRATION_1_2)` en `create`.
  - En el `companion object` va `val MIGRATION_1_2 = object : Migration(1, 2) { override fun migrate(db: SupportSQLiteDatabase) { ... } }`, cuyos `db.execSQL(...)` son **exactamente** las sentencias `createSql` de las tablas `collections` y `document_collections` y de su índice, tomadas de `app/schemas/.../2.json` después del primer build, con `${TABLE_NAME}` reemplazado por el nombre real.
  - No usar `fallbackToDestructiveMigration`: perdería la página recordada y los favoritos.

- [ ] **Paso 8: repositorio.** En `LibraryRepository`:
  - `private val collectionsDao = db.collections()`;
  - `internal val documentsDao get() = dao` (para `FileActions`, T2);
  - métodos que delegan:
    - `favorites()`, `setFavorite(ids, value)`;
    - `collections()`, `createCollection(name) = collectionsDao.create(name.trim(), clock())`, `renameCollection(id, name)`, `deleteCollection(id)`;
    - `addToCollection(collectionId, ids)`, `removeFromCollection(collectionId, ids)`, `collectionDocuments(id)`.

- [ ] **Paso 9: verificar y commit.** Comando completo: **54** pruebas, `BUILD SUCCESSFUL`, y `app/schemas/.../2.json` generado y agregado al commit (1.json queda igual). Commit `feat: colecciones, favoritos y cambio de ruta en el índice (Room v2 con migración)`.

---

### Tarea 2: Archivos — nombres, operaciones seguras, papelera, compartir y aviso al visor

**Files:**
- Create: `app/src/main/java/app/pdfbiblioteca/files/FileNames.kt`, `FileOps.kt`, `FileActions.kt`, `TrashRequest.kt`, `ShareIntents.kt`
- Create: `app/src/main/res/xml/file_paths.xml`
- Modify: `app/src/main/AndroidManifest.xml`, `app/src/main/java/app/pdfbiblioteca/PdfBibliotecaApp.kt`
- Test: `app/src/test/java/app/pdfbiblioteca/files/FileNamesTest.kt`, `FileOpsTest.kt`

**Interfaces:**
- Consumes: T1 (`LibraryRepository.documentsDao`, `DocumentDao.movePath/insert/deleteAll`).
- Produces:
  - `FileNames.sanitize(input): String?`, `FileNames.copyName(name, taken: (String) -> Boolean): String`;
  - `FileError` (con `message`) y `FileOpResult`;
  - `FileOps.rename/move/copy`;
  - `FileActions(app: PdfBibliotecaApp, repo: LibraryRepository)` (recibe la App porque llama a `notifyFilesChanged`):
    - `rename(doc, newName): FileError?`;
    - `move(docs, dir): BatchResult`;
    - `copy(docs, dir): BatchResult`;
    - `forgetDeleted(docs)`;
  - `TrashRequest.create(context, paths): IntentSender?`, `TrashRequest.deletePermanently(paths): List<String>`;
  - `ShareIntents.forPaths(context, paths): Intent`;
  - `PdfBibliotecaApp.fileEvents: SharedFlow<Set<String>>` (rutas viejas tocadas) y `PdfBibliotecaApp.fileActions`.

- [ ] **Paso 1: pruebas de `FileNames` (fallan).**

```kotlin
package app.pdfbiblioteca.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileNamesTest {
    @Test fun sanitize_agregaPdfYRecorta() {
        assertEquals("Informe final.pdf", FileNames.sanitize("  Informe final  "))
        assertEquals("Informe.pdf", FileNames.sanitize("Informe.PDF"))
    }

    @Test fun sanitize_rechazaVaciosYSeparadores() {
        assertNull(FileNames.sanitize("   "))
        assertNull(FileNames.sanitize(".pdf"))
        assertNull(FileNames.sanitize("a/b"))
        assertNull(FileNames.sanitize(".."))
    }

    @Test fun copyName_primeraYSiguientes() {
        assertEquals("Doc (copia).pdf", FileNames.copyName("Doc.pdf") { false })
        val taken = setOf("Doc (copia).pdf", "Doc (copia 2).pdf")
        assertEquals("Doc (copia 3).pdf", FileNames.copyName("Doc.pdf") { it in taken })
    }

    @Test fun sanitize_rechazaNombresDemasiadoLargos() {
        assertNull(FileNames.sanitize("a".repeat(252)))
        assertEquals("a".repeat(251) + ".pdf", FileNames.sanitize("a".repeat(251)))
    }
}
```

- [ ] **Paso 2: `FileNames`.**

```kotlin
package app.pdfbiblioteca.files

object FileNames {
    private const val MAX_BYTES = 255

    /** Nombre válido terminado en .pdf, o null. Se quita un ".pdf" escrito por el usuario y se vuelve a poner. */
    fun sanitize(input: String): String? {
        val base = input.trim().removeSuffixIgnoreCase(".pdf").trim()
        if (base.isEmpty() || base == "." || base == "..") return null
        if (base.any { it == '/' || it == '\u0000' }) return null
        val name = "$base.pdf"
        return if (name.toByteArray(Charsets.UTF_8).size > MAX_BYTES) null else name
    }

    /** "Doc.pdf" → "Doc (copia).pdf", "Doc (copia 2).pdf", … el primero libre. */
    fun copyName(name: String, taken: (String) -> Boolean): String {
        val base = name.removeSuffixIgnoreCase(".pdf")
        var n = 1
        while (true) {
            val candidate = if (n == 1) "$base (copia).pdf" else "$base (copia $n).pdf"
            if (!taken(candidate)) return candidate
            n++
        }
    }

    private fun String.removeSuffixIgnoreCase(suffix: String): String =
        if (endsWith(suffix, ignoreCase = true)) dropLast(suffix.length) else this
}
```

- [ ] **Paso 3: pruebas de `FileOps` (fallan).** Pruebas JVM con `@get:Rule val tmp = TemporaryFolder()`:

```kotlin
package app.pdfbiblioteca.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileOpsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun pdf(dir: File, name: String, content: String = "contenido"): File =
        File(dir, name).apply { parentFile!!.mkdirs(); writeText(content) }

    @Test fun rename_cambiaElNombre() {
        val a = pdf(tmp.root, "a.pdf")
        val r = FileOps.rename(a.path, "b.pdf")
        assertEquals(FileOpResult.Ok(File(tmp.root, "b.pdf").path), r)
        assertFalse(a.exists())
        assertEquals("contenido", File(tmp.root, "b.pdf").readText())
    }

    @Test fun rename_destinoExistente_noTocaNada() {
        val a = pdf(tmp.root, "a.pdf", "A")
        pdf(tmp.root, "b.pdf", "B")
        assertEquals(FileOpResult.Failed(FileError.AlreadyExists), FileOps.rename(a.path, "b.pdf"))
        assertEquals("A", a.readText())
        assertEquals("B", File(tmp.root, "b.pdf").readText())
    }

    @Test fun rename_origenInexistente() {
        assertEquals(FileOpResult.Failed(FileError.NotFound), FileOps.rename(File(tmp.root, "x.pdf").path, "y.pdf"))
    }

    @Test fun move_aOtraCarpeta() {
        val a = pdf(tmp.root, "a.pdf")
        val dest = tmp.newFolder("destino")
        val r = FileOps.move(a.path, dest.path)
        assertEquals(FileOpResult.Ok(File(dest, "a.pdf").path), r)
        assertFalse(a.exists())
    }

    @Test fun move_conflicto_noTocaNada() {
        val a = pdf(tmp.root, "a.pdf", "A")
        val dest = tmp.newFolder("destino")
        pdf(dest, "a.pdf", "otro")
        assertEquals(FileOpResult.Failed(FileError.AlreadyExists), FileOps.move(a.path, dest.path))
        assertEquals("A", a.readText())
    }

    @Test fun copy_aOtraCarpetaConservaNombre() {
        val a = pdf(tmp.root, "a.pdf")
        val dest = tmp.newFolder("destino")
        assertEquals(FileOpResult.Ok(File(dest, "a.pdf").path), FileOps.copy(a.path, dest.path))
        assertTrue(a.exists())
        assertEquals("contenido", File(dest, "a.pdf").readText())
    }

    @Test fun copy_mismaCarpetaEsDuplicarYNoDejaTemporales() {
        val a = pdf(tmp.root, "a.pdf")
        assertEquals(FileOpResult.Ok(File(tmp.root, "a (copia).pdf").path), FileOps.copy(a.path, tmp.root.path))
        assertEquals(setOf("a.pdf", "a (copia).pdf"), tmp.root.list()!!.toSet())
    }
}
```

- [ ] **Paso 4: `FileOps`.**

```kotlin
package app.pdfbiblioteca.files

import java.io.File
import java.io.IOException

enum class FileError(val message: String) {
    InvalidName("El nombre no es válido."),
    AlreadyExists("Ya existe un archivo con ese nombre en esa carpeta."),
    NotFound("El archivo ya no existe."),
    NoSpace("No hay espacio suficiente."),
    Failed("No se pudo completar la operación."),
}

sealed interface FileOpResult {
    data class Ok(val path: String) : FileOpResult
    data class Failed(val error: FileError) : FileOpResult
}

/** Operaciones sobre java.io.File que nunca dejan un archivo a medias. Bloqueantes: llamar desde Dispatchers.IO. */
object FileOps {

    fun rename(path: String, newName: String): FileOpResult {
        val src = File(path)
        if (!src.isFile) return FileOpResult.Failed(FileError.NotFound)
        val dst = File(src.parentFile, newName)
        if (dst.path == src.path) return FileOpResult.Ok(src.path)
        // Cambio solo de mayúsculas: en FAT/sdcardfs "existe" el mismo archivo; se renombra en dos pasos.
        if (dst.exists() && !dst.path.equals(src.path, ignoreCase = true)) return FileOpResult.Failed(FileError.AlreadyExists)
        if (dst.exists()) {
            val mid = File(src.parentFile, ".${src.name}.renombrando")
            if (!src.renameTo(mid)) return FileOpResult.Failed(FileError.Failed)
            return if (mid.renameTo(dst)) FileOpResult.Ok(dst.path) else {
                mid.renameTo(src)
                FileOpResult.Failed(FileError.Failed)
            }
        }
        return if (src.renameTo(dst)) FileOpResult.Ok(dst.path) else FileOpResult.Failed(FileError.Failed)
    }

    fun move(path: String, targetDir: String): FileOpResult {
        val src = File(path)
        if (!src.isFile) return FileOpResult.Failed(FileError.NotFound)
        val dir = File(targetDir)
        val dst = File(dir, src.name)
        if (dst.path == src.path) return FileOpResult.Ok(src.path)
        if (dst.exists()) return FileOpResult.Failed(FileError.AlreadyExists)
        if (src.renameTo(dst)) return FileOpResult.Ok(dst.path)
        // Otro volumen (p. ej. tarjeta SD): copiar y después borrar el original.
        val copied = copyAtomically(src, dst)
        if (copied != null) return FileOpResult.Failed(copied)
        if (!src.delete()) {
            dst.delete()
            return FileOpResult.Failed(FileError.Failed)
        }
        return FileOpResult.Ok(dst.path)
    }

    /** Copia a la carpeta. Si ya hay un archivo con ese nombre (o es la misma carpeta), usa "X (copia).pdf". */
    fun copy(path: String, targetDir: String): FileOpResult {
        val src = File(path)
        if (!src.isFile) return FileOpResult.Failed(FileError.NotFound)
        val dir = File(targetDir)
        val name = if (File(dir, src.name).exists()) FileNames.copyName(src.name) { File(dir, it).exists() } else src.name
        val dst = File(dir, name)
        val error = copyAtomically(src, dst)
        return if (error == null) FileOpResult.Ok(dst.path) else FileOpResult.Failed(error)
    }

    /** null si salió bien. Copia a un temporal oculto en la carpeta destino y lo renombra al final. */
    private fun copyAtomically(src: File, dst: File): FileError? {
        val dir = dst.parentFile ?: return FileError.Failed
        if (!dir.isDirectory) return FileError.NotFound
        if (dir.usableSpace in 0 until src.length()) return FileError.NoSpace
        val part = File(dir, ".${dst.name}.part")
        return try {
            src.inputStream().use { input -> part.outputStream().use { output -> input.copyTo(output) } }
            part.setLastModified(src.lastModified())
            if (part.renameTo(dst)) null else FileError.Failed
        } catch (e: IOException) {
            if (dir.usableSpace < src.length()) FileError.NoSpace else FileError.Failed
        } finally {
            if (part.exists()) part.delete()
        }
    }
}
```

  Correr `FileNamesTest` y `FileOpsTest`: 11 pruebas en verde (en total, 65).

- [ ] **Paso 5: aviso al visor.** En `PdfBibliotecaApp`:

```kotlin
    private val _fileEvents = MutableSharedFlow<Set<String>>(extraBufferCapacity = 16)
    /** Rutas (viejas) de archivos que la app renombró, movió o borró. El visor suelta lo que tenga abierto de ellas. */
    val fileEvents: SharedFlow<Set<String>> = _fileEvents.asSharedFlow()
    internal fun notifyFilesChanged(paths: Set<String>) { _fileEvents.tryEmit(paths) }

    val fileActions: FileActions by lazy { FileActions(this, library) }
```

- [ ] **Paso 6: `FileActions`.**

```kotlin
package app.pdfbiblioteca.files

import android.media.MediaScannerConnection
import app.pdfbiblioteca.PdfBibliotecaApp
import app.pdfbiblioteca.library.Document
import app.pdfbiblioteca.library.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class BatchResult(val done: Int, val failures: List<Pair<Document, FileError>>) {
    /** Mensaje corto para el usuario, o null si todo salió bien. */
    fun summary(verb: String): String? = when {
        failures.isEmpty() -> null
        failures.size == 1 && done == 0 -> failures[0].second.message
        else -> "$done $verb, ${failures.size} con error: ${failures.first().second.message}"
    }
}

/** Coordina disco + índice + MediaStore + aviso al visor. */
class FileActions(private val app: PdfBibliotecaApp, private val repo: LibraryRepository) {
    private val dao get() = repo.documentsDao

    suspend fun rename(doc: Document, input: String): FileError? = withContext(Dispatchers.IO) {
        val name = FileNames.sanitize(input) ?: return@withContext FileError.InvalidName
        when (val r = FileOps.rename(doc.path, name)) {
            is FileOpResult.Failed -> r.error
            is FileOpResult.Ok -> {
                dao.movePath(doc.id, r.path, name)
                touched(old = listOf(doc.path), new = listOf(r.path))
                null
            }
        }
    }

    suspend fun move(docs: List<Document>, dir: String): BatchResult = withContext(Dispatchers.IO) {
        val failures = ArrayList<Pair<Document, FileError>>()
        val old = ArrayList<String>()
        val new = ArrayList<String>()
        for (doc in docs) {
            when (val r = FileOps.move(doc.path, dir)) {
                is FileOpResult.Failed -> failures += doc to r.error
                is FileOpResult.Ok -> {
                    dao.movePath(doc.id, r.path, File(r.path).name)
                    old += doc.path
                    new += r.path
                }
            }
        }
        touched(old, new)
        BatchResult(docs.size - failures.size, failures)
    }

    suspend fun copy(docs: List<Document>, dir: String): BatchResult = withContext(Dispatchers.IO) {
        val failures = ArrayList<Pair<Document, FileError>>()
        val new = ArrayList<String>()
        for (doc in docs) {
            when (val r = FileOps.copy(doc.path, dir)) {
                is FileOpResult.Failed -> failures += doc to r.error
                is FileOpResult.Ok -> {
                    val f = File(r.path)
                    val now = System.currentTimeMillis()
                    dao.insert(
                        Document(
                            path = r.path, name = f.name, sizeBytes = f.length(), modifiedAt = f.lastModified(),
                            addedAt = now, firstSeenAt = now, pageCount = doc.pageCount,
                        )
                    )
                    new += r.path
                }
            }
        }
        touched(emptyList(), new)
        BatchResult(docs.size - failures.size, failures)
    }

    /** Después de que el usuario confirmó la papelera (o el borrado definitivo): saca las filas y avisa. */
    suspend fun forgetDeleted(docs: List<Document>) = withContext(Dispatchers.IO) {
        dao.deleteAll(docs.map { it.id })
        touched(old = docs.map { it.path }, new = emptyList())
    }

    private fun touched(old: List<String>, new: List<String>) {
        val all = (old + new).toTypedArray()
        if (all.isNotEmpty()) MediaScannerConnection.scanFile(app, all, null, null)
        if (old.isNotEmpty()) app.notifyFilesChanged(old.toSet())
    }
}
```

- [ ] **Paso 7: papelera.**

```kotlin
package app.pdfbiblioteca.files

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.provider.MediaStore
import java.io.File

/** Borrado con la papelera de Android: el sistema pide confirmación y el archivo se puede recuperar por un tiempo. */
object TrashRequest {

    /** IntentSender del diálogo del sistema, o null si algún archivo no está en MediaStore (entonces se usa el borrado definitivo). */
    fun create(context: Context, paths: List<String>): IntentSender? {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val ids = HashMap<String, Long>()
        paths.chunked(500).forEach { chunk ->
            val selection = "${MediaStore.Files.FileColumns.DATA} IN (${chunk.joinToString(",") { "?" }})"
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DATA),
                selection, chunk.toTypedArray(), null,
            )?.use { c ->
                while (c.moveToNext()) ids[c.getString(1)] = c.getLong(0)
            }
        }
        if (paths.any { it !in ids }) return null
        val uris = paths.map { ContentUris.withAppendedId(collection, ids.getValue(it)) }
        // Si el sistema rechaza la solicitud (p. ej. un tipo de archivo que no acepta), se usa el borrado definitivo.
        return runCatching { MediaStore.createTrashRequest(context.contentResolver, uris, true).intentSender }.getOrNull()
    }

    /** Borrado definitivo (sin papelera). Devuelve las rutas que sí se borraron. Bloqueante. */
    fun deletePermanently(paths: List<String>): List<String> = paths.filter { File(it).delete() || !File(it).exists() }
}
```

- [ ] **Paso 8: compartir.**
  - `res/xml/file_paths.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<paths>
    <external-path name="almacenamiento" path="." />
    <root-path name="raiz" path="." />
</paths>
```

  - En el manifest, dentro de `<application>`:

```xml
        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="${applicationId}.files"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data
                android:name="android.support.FILE_PROVIDER_PATHS"
                android:resource="@xml/file_paths" />
        </provider>
```

  - `ShareIntents.kt`:

```kotlin
package app.pdfbiblioteca.files

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object ShareIntents {
    fun forPaths(context: Context, paths: List<String>): Intent {
        val uris = paths.map { FileProvider.getUriForFile(context, "${context.packageName}.files", File(it)) }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
        }
        send.type = "application/pdf"
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, if (uris.size == 1) "Compartir PDF" else "Compartir ${uris.size} PDFs")
    }
}
```

  Si lint marca `root-path` o algo del provider, reportarlo (no desactivar lint de forma global).

- [ ] **Paso 9: verificar y commit.** Comando completo: **65** pruebas, `BUILD SUCCESSFUL`. Commit `feat: operaciones de archivo seguras, papelera, compartir y aviso al visor`.

---

### Tarea 3: Biblioteca — selección múltiple, acciones y selector de carpetas (UI)

**Files:**
- Modify: `app/src/main/java/app/pdfbiblioteca/library/LibraryViewModel.kt`, `LibraryScreen.kt`
- Create: `app/src/main/java/app/pdfbiblioteca/library/SelectionBar.kt`, `FileDialogs.kt`, `FolderPicker.kt`

**Interfaces:**
- Consumes: T1 (repo favoritos y colecciones), T2 (`app.fileActions`, `TrashRequest`, `ShareIntents`, `BatchResult.summary`, `FileError.message`).
- Produces: en el VM:
  - `selection: StateFlow<Set<Long>>`;
  - `toggleSelect(doc)`, `clearSelection()`, `selectedDocuments(): List<Document>` (de la lista actual);
  - `messages: SharedFlow<String>` (para Snackbar);
  - `busy: StateFlow<Boolean>`;
  - `rename(doc, name)`, `move(dir)`, `copy(dir)`, `duplicate()`, `setFavoriteSelected(value)`, `addSelectedToCollection(collectionId)`, `createCollectionAndAdd(name)`, `forgetDeleted(docs)`.

Sin pruebas nuevas (siguen 65). Archivos nuevos para no seguir inflando `LibraryScreen.kt`.

Requisitos:

1. **Selección.**
   - En `DocumentRow` se cambia `clickable` por `combinedClickable(onClick, onLongClick)`:
     - mantener presionado → `vm.toggleSelect(doc)`;
     - con selección activa, un toque también selecciona o deselecciona en vez de abrir.
   - Fila seleccionada: fondo `MaterialTheme.colorScheme.secondaryContainer` y, en lugar de la miniatura, un círculo de 48 dp con `Icons.Default.Check`.
   - Si el documento es favorito (`doc.favorite`), mostrar `Icons.Default.Favorite` chico (16 dp, color `primary`) al final de la línea de datos.
   - La selección guarda ids. Si la lista cambia y un id seleccionado ya no está, se quita de la selección.
   - `BackHandler(enabled = selection.isNotEmpty()) { vm.clearSelection() }`.
2. **Barra de selección** (`SelectionBar.kt`). Con la selección activa reemplaza la barra de búsqueda y las pestañas:
   - a la izquierda `IconButton(Icons.Default.Close, "Cancelar selección")` y el texto "N seleccionado(s)";
   - a la derecha:
     - `Icons.Default.Share` ("Compartir") → `startActivity(ShareIntents.forPaths(...))` dentro de `runCatching`;
     - `Icons.Default.Favorite` / `FavoriteBorder` ("Favorito"). Si todos los seleccionados son favoritos, quita la marca; si no, la pone;
     - `Icons.Default.Delete` ("Borrar");
     - `MoreVert` con: "Renombrar…" (solo si hay 1), "Mover a…", "Copiar a…", "Duplicar" (copia en la misma carpeta de cada archivo) y "Agregar a colección…".
3. **Borrar.**
   - Llamar a `TrashRequest.create(context, paths)` en `Dispatchers.IO`.
   - Si devuelve un `IntentSender`, lanzarlo con `rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult())`. Con `RESULT_OK` → `vm.forgetDeleted(docs)` y Snackbar "Movido a la papelera". Si el usuario cancela, no hacer nada.
   - Si devuelve `null` → `AlertDialog`:
     - título "¿Borrar definitivamente?";
     - texto "N archivo(s) se borrarán del teléfono. No se puede deshacer.";
     - botón "Borrar": `TrashRequest.deletePermanently` en IO, luego `forgetDeleted` de los borrados;
     - botón "Cancelar".
   - Se limpia la selección.
4. **Renombrar** (`FileDialogs.kt`). `AlertDialog`:
   - título "Renombrar";
   - `OutlinedTextField` con el nombre sin ".pdf", seleccionado entero al abrir (`TextFieldValue` con `TextRange(0, len)`) y con foco;
   - botón "Renombrar", habilitado si `FileNames.sanitize` no es null;
   - si `vm.rename` devuelve un error, mostrar `error.message` en `supportingText` y dejar el diálogo abierto. Si no, cerrar y limpiar la selección.
5. **Selector de carpetas** (`FolderPicker.kt`). Diálogo a pantalla completa (`Dialog` con `DialogProperties(usePlatformDefaultWidth = false)`) con un `Scaffold`:
   - Barra superior:
     - título "Mover a" o "Copiar a";
     - debajo, la ruta actual abreviada: `/storage/emulated/0` se muestra como "Teléfono" y las tarjetas SD como "Tarjeta SD";
     - botón atrás (`ArrowBack`): sube una carpeta; en la raíz cierra.
   - Lista:
     - las subcarpetas de la carpeta actual, sin ocultas (las que empiezan con "."), ordenadas sin distinguir mayúsculas;
     - se listan en `Dispatchers.IO`;
     - tocar una entra en ella.
   - Raíces:
     - `Environment.getExternalStorageDirectory()`;
     - y cada `StorageManager.storageVolumes` con `directory` no nulo, que no sea primario y esté montado.
     - Si hay más de una raíz, la pantalla inicial las muestra como lista ("Teléfono", "Tarjeta SD").
   - Abajo:
     - `TextButton("Nueva carpeta")` abre un diálogo con el nombre. Rechaza vacío, "/" y nombres existentes, con mensaje. Al crear la carpeta (`mkdir` en IO), entra en ella;
     - `Button("Mover aquí")` o `Button("Copiar aquí")`, que llama al callback con la ruta.
   - `Android/data` y `Android/obb` no se muestran.
6. **Mover / Copiar / Duplicar.**
   - Llaman a `vm.move(dir)`, `vm.copy(dir)`, o a `vm.copy` con la carpeta de cada documento (`File(doc.path).parent`; si hay varios documentos de carpetas distintas, cada uno se duplica en la suya).
   - Mientras corre se muestra un `LinearProgressIndicator` bajo la barra (`vm.busy: StateFlow<Boolean>`).
   - Al terminar, Snackbar con:
     - `BatchResult.summary("movidos")`, `summary("copiados")`, etc.;
     - o, si todo salió bien, "N movido(s)", "N copiado(s)", "Duplicado".
   - Se limpia la selección.
7. **Agregar a colección.** `AlertDialog` "Agregar a colección":
   - lista de colecciones (`repo.collections()`) con `RadioButton`, más la fila "Nueva colección…" con un `OutlinedTextField`;
   - botón "Agregar", que llama a `vm.addSelectedToCollection(id)` o a `vm.createCollectionAndAdd(nombre)`;
   - Snackbar "Agregado a «Nombre»".
8. **Mensajes.** `LibraryContent` usa `SnackbarHost` y recoge `vm.messages` en un `LaunchedEffect`.

- [ ] **Paso 1:** implementar.
- [ ] **Paso 2:** verificar: comando completo, 65 pruebas, `BUILD SUCCESSFUL`.
- [ ] **Paso 3:** commit `feat: selección múltiple con compartir, favorito, borrar, renombrar, mover, copiar y colecciones`.

---

### Tarea 4: Menú lateral — Biblioteca, Favoritos y Colecciones (UI)

**Files:**
- Create: `app/src/main/java/app/pdfbiblioteca/library/LibraryDrawer.kt`
- Modify: `LibraryViewModel.kt`, `LibraryScreen.kt`

**Interfaces:**
- Consumes: T1 (`favorites()`, `collections()`, `collectionDocuments(id)`, `renameCollection`, `deleteCollection`, `removeFromCollection`) y la selección de T3.
- Produces: `sealed interface LibrarySource { Main; Favorites; data class Collection(val id: Long, val name: String) }` y en el VM `source: StateFlow<LibrarySource>`, `selectSource(source)`, `collections: StateFlow<List<CollectionWithCount>>`, `favoritesCount: StateFlow<Int>`, `createCollection(name)`, `renameCurrentCollection(name)`, `deleteCurrentCollection()`, `removeSelectedFromCollection()`.

Requisitos:

1. **Menú lateral.** `ModalNavigationDrawer` alrededor del `Scaffold` de la biblioteca, con `ModalDrawerSheet`:
   - título "PDF Biblioteca" (`titleLarge`, padding 16 dp);
   - `NavigationDrawerItem` "Biblioteca" (`Icons.Default.Home`) y "Favoritos" (`Icons.Default.Favorite`), con el contador de favoritos como badge;
   - `HorizontalDivider` y el subtítulo "Colecciones";
   - una `NavigationDrawerItem` por colección (`Icons.Default.List`), con su contador;
   - al final, "Nueva colección" (`Icons.Default.Add`), que abre un diálogo con el nombre.
   - Elegir un ítem cierra el menú.
   - En la barra de búsqueda se agrega a la izquierda un `IconButton(Icons.Default.Menu, "Menú")` que abre el menú.
2. **Fuente de la lista.** `documents` pasa a combinar también `source`:
   - con búsqueda no vacía: búsqueda global, como hoy;
   - `Main`: las pestañas de hoy;
   - `Favorites`: `repo.favorites()`;
   - `Collection(id)`: `repo.collectionDocuments(id)`.
   - Fuera de `Main` no se muestran las pestañas. En su lugar, bajo la barra va una fila con el título ("Favoritos" o el nombre de la colección).
   - En una colección, esa fila tiene un ⋮ con "Renombrar colección…" y "Borrar colección" (confirma con "Se borra solo la colección; los PDFs quedan en el teléfono.").
3. **Estados vacíos.**
   - Favoritos: "Aún no tienes favoritos. Mantén presionado un PDF y toca ♥."
   - Colección: "Esta colección está vacía. Mantén presionado un PDF y elige «Agregar a colección»."
4. **Quitar de la colección.** Dentro de una colección, el menú ⋮ de la barra de selección agrega "Quitar de esta colección" (`vm.removeSelectedFromCollection()`), que no toca los archivos.
5. **Atrás.**
   - Con la selección activa: limpia la selección (T3).
   - Con el menú abierto: lo cierra.
   - Con una fuente distinta de `Main`: vuelve a `Main`.
6. Si se borra la colección que se está mostrando, la fuente vuelve a `Main`. Si una colección deja de existir (por ejemplo, se borró), también.

- [ ] **Paso 1:** implementar.
- [ ] **Paso 2:** verificar: comando completo, 65 pruebas.
- [ ] **Paso 3:** commit `feat: menú lateral con favoritos y colecciones`.

---

### Tarea 5: Visor — compartir, información y soltar documentos tocados

**Files:**
- Modify: `app/src/main/java/app/pdfbiblioteca/viewer/ParkingSlot.kt`, `ViewerViewModel.kt`, `ViewerScreen.kt`
- Test: `app/src/test/java/app/pdfbiblioteca/viewer/ParkingSlotTest.kt` (agregar 1 prueba → total 66)

**Interfaces:**
- Consumes: T2 (`PdfBibliotecaApp.fileEvents`, `ShareIntents`).

Requisitos:

1. **`ParkingSlot.evictIf(predicate: (K) -> Boolean)`.** Si hay algo estacionado y su clave cumple el predicado, lo cierra y vacía el slot (`@Synchronized`). Prueba nueva en `ParkingSlotTest`:

```kotlin
    @Test fun evictIf_cierraSoloSiCumple() {
        val slot = ParkingSlot<String, Res>()
        val r = Res()
        slot.park("a", r)
        slot.evictIf { it == "b" }
        assertFalse(r.closed)
        slot.evictIf { it == "a" }
        assertTrue(r.closed)
        assertNull(slot.peek())
    }
```

   Con esta prueba el total pasa a **66**.
2. **Soltar lo tocado.** En `ViewerViewModel.init`: `viewModelScope.launch { pdfApp.fileEvents.collect { paths -> parked.evictIf { it.scheme == "file" && it.path in paths }; purgeCache() } }`.
   - Si `textUri` (el `PdfText` abierto) es un `file://` cuya ruta está en `paths`, también `closeText()` (bajo `textLock`).
   - El documento **actual** no se toca, porque mientras el visor está abierto la biblioteca no está en pantalla.
3. **Menú ⋮ del visor**, en `extraItems`, después de "Copiar texto de esta página". Ambos ítems solo aparecen si el documento abierto tiene ruta real (`uri.scheme == "file"`); para eso el VM expone `currentPath(): String?`.
   - **"Compartir"** → `ShareIntents.forPaths(context, listOf(path))`, con `runCatching { startActivity }`.
   - **"Información"** → `AlertDialog` con título = nombre del documento. El texto tiene 5 líneas:
     - "Carpeta: …" (la carpeta, con `/storage/emulated/0` mostrado como "Teléfono");
     - "Tamaño: …" (`Formatters.size`);
     - "Páginas: N";
     - "Modificado: …" (`Formatters.date`);
     - "Ruta: …" (la ruta completa, seleccionable dentro de `SelectionContainer`).
     - Los datos de archivo se leen en IO (`File(path).length()` y `lastModified()`).
     - Botón "Cerrar".

- [ ] **Paso 1:** prueba nueva (falla), implementar `evictIf`, luego el resto.
- [ ] **Paso 2:** verificar: comando completo, **66** pruebas.
- [ ] **Paso 3:** commit `feat: compartir e información en el visor; el visor suelta documentos renombrados o borrados`.

**Checklist manual en el dispositivo** (el orquestador la entrega con el APK):
1. Al actualizar, la app abre normal y conserva favoritos y páginas recordadas (migración de la base de datos).
2. Mantener presionado un PDF lo selecciona; tocar otros los suma. Atrás cancela la selección.
3. Renombrar: el nombre cambia en la biblioteca y en Archivos; al abrirlo sigue en la página donde quedó. Un nombre repetido muestra el aviso y no cambia nada.
4. Mover a otra carpeta (con "Nueva carpeta"): desaparece de la vieja en la app Archivos y aparece en la nueva; conserva página y favorito.
5. Copiar a… y Duplicar: aparece "X (copia).pdf".
6. Borrar: Android pide confirmación y el PDF desaparece. Se puede recuperar desde la papelera de Archivos.
7. Compartir uno y varios PDFs (por ejemplo a WhatsApp o Gmail): llegan bien.
8. Favorito (♥) y "Agregar a colección…": el menú lateral muestra Favoritos y las colecciones con su contador. Dentro de una colección, "Quitar de esta colección" no borra el archivo. Renombrar y borrar una colección funciona.
9. Abrir un PDF, volver, renombrarlo o borrarlo desde la biblioteca y volver a abrirlo: abre el archivo correcto (o avisa que ya no existe), nunca el viejo.
10. Visor → ⋮ → "Compartir" e "Información".

---

## Fuera de alcance de la Fase 4

- Renombrar o mover desde el visor (se hace desde la biblioteca).
- Indexar los PDFs abiertos con "Abrir con" desde otras apps.
- Ordenar dentro de Favoritos y Colecciones (se muestran por nombre).
- Restaurar desde la papelera dentro de la app (se usa la papelera del sistema).
- Unir PDFs (Fase 5).
