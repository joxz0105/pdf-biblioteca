# Fase 5 — Edición de páginas: Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Se pueden editar las páginas de un PDF y unir varios PDFs:
- **Editor de páginas:** una cuadrícula de miniaturas. Tocar selecciona; mantener presionado y arrastrar reordena. Las acciones son **rotar** 90°, **quitar**, **extraer** las seleccionadas a un PDF nuevo y **deshacer**.
- **Guardado seguro:** el PDF editado se escribe primero a un temporal. Después el usuario elige "Reemplazar original" (un solo `rename`, sin ventana para dejar un archivo corrupto) o "Guardar como nuevo".
- **Unir:** desde la biblioteca, con 2 o más PDFs seleccionados, "Unir…" pide el orden y el nombre y crea un PDF nuevo.
- **Entradas:** en el visor, ⋮ → "Editar páginas". En la biblioteca, con 1 PDF seleccionado, "Editar páginas".
- **Al guardar** se abre el resultado en el visor. Al reemplazar se conservan la fila (favorito, colecciones) y la página recordada (ajustada si quedaron menos páginas).

**Architecture:**
- **Paquete nuevo `app.pdfbiblioteca.pages`:**
  - `PageEdits`: lógica pura de la lista editada (quitar, rotar, mover, extraer). Probada en la JVM.
  - `PdfPages`: escribe un PDF editado y une PDFs con PdfBox-Android. Probado con Robolectric sobre PDFs generados en la prueba.
  - `PageJobs`: orquesta escribir el temporal (fuera del candado del índice, porque puede tardar) y confirmarlo con `FileActions` (bajo el candado).
  - `PageEditorViewModel` y `PageEditorScreen`: la pantalla del editor. Las miniaturas se dibujan con `PdfRenderer` (reutiliza `viewer.PdfSession`).
- **Archivos:**
  - `SafeWrite`: escribe un temporal oculto con fsync.
  - `FileActions` gana `replaceWith` (rename sobre el original + actualizar la fila) y `addNew` (rename al nombre final + fila nueva).
  - `DocumentDao` gana `updateAfterEdit` e `insertFresh`.
- **Navegación:** `MainActivity` gana el estado "editando" (`editPath`). El visor puede abrir un documento "en fresco" (sin reutilizar el estacionado), para mostrar el archivo recién reemplazado.

**Tech Stack:** el de las fases anteriores. Sin dependencias nuevas (PdfBox-Android 2.0.27.0 ya está; `PDFMergerUtility` viene incluido).

Spec: `docs/superpowers/specs/2026-12-06-pdf-biblioteca-design.md` (secciones 3.4, 4 y 5.5).

## Global Constraints

- Paquete `app.pdfbiblioteca`. Código nuevo de edición en `app.pdfbiblioteca.pages`. Archivos en `app.pdfbiblioteca.files`, datos en `app.pdfbiblioteca.library`, visor en `app.pdfbiblioteca.viewer`. `pages` puede usar `library`, `files` y, para dibujar, `viewer.PdfSession`, `viewer.SizedLruCache` y `viewer.PdfText.tempDir`. `viewer` no depende de `pages`.
- `minSdk = 33`, `compileSdk = 35`, `targetSdk = 35`, JVM 17. Versiones existentes sin cambios. **Ninguna dependencia nueva.**
- **Se compila en la PC.** Comando de verificación, desde Git Bash en la raíz del repo:
  `ANDROID_HOME='D:\Android\sdk' GRADLE_USER_HOME='D:\Android\gradle-home' /d/Android/gradle-8.11.1/bin/gradle testDebugUnitTest assembleRelease --console=plain`
  Debe terminar en `BUILD SUCCESSFUL`, con todas las pruebas en verde y sin warnings nuevos del compilador. El conteo de pruebas se toma sumando `tests=` en `app/build/test-results/testDebugUnitTest/*.xml` (hoy son **72**). El orquestador hace `git push`; los implementadores solo hacen commit.
- Nunca se tocan `keystore/`, `keystore.properties`, `local.properties` ni `.github/`.
- Tiempos en epoch millis. Páginas base 0 en código; la UI muestra base 1.
- Textos de UI en español.
- Disco, base de datos, PdfBox y MediaStore nunca en el hilo principal.
- **Nada a medias:** el PDF nuevo se escribe completo a un temporal oculto **en la carpeta destino** (mismo volumen) y se sincroniza a disco (`fd.sync()`); recién entonces un `rename` lo pone en su lugar. Si algo falla, se borra el temporal y el original queda intacto.
- Los guardados corren en `NonCancellable`: cerrar la pantalla no corta un guardado a la mitad ni deja temporales.
- La identidad de un documento es su ruta. **Reemplazar** conserva la fila (`id`, favorito, colecciones, `lastPage` ajustada). **Guardar como nuevo / extraer / unir** crean una fila nueva.
- Después de tocar archivos: `MediaScannerConnection.scanFile` y `PdfBibliotecaApp.notifyFilesChanged` (lo hace `FileActions.touched`).
- No se editan PDFs cifrados (con o sin contraseña de apertura): mensaje "Este PDF está protegido: no se pueden editar sus páginas."
- Solo se editan documentos con ruta real (`file://`). Un PDF abierto desde otra app como `content://` no muestra "Editar páginas".
- Solo íconos de `Icons.Default` / `Icons.AutoMirrored` del set básico de Material3 (sin `material-icons-extended`). Útiles: `Refresh` (rotar), `Delete`, `Check`, `CheckCircle`, `Close`, `MoreVert`, `KeyboardArrowUp`/`Down`, `ArrowBack` (AutoMirrored). No hay ícono de deshacer: se usa `TextButton("Deshacer")`.
- Commits con formato `tipo: descripción`, terminados en una línea en blanco y luego `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.

## Estructura de archivos

```
app/src/main/java/app/pdfbiblioteca/
    PdfBibliotecaApp.kt                                   (modificar, T2: pageJobs)
    MainActivity.kt                                       (modificar, T4: editPath, openFresh)
    pages/PageEdits.kt  pages/PdfPages.kt                 (crear, T1)
    pages/PageJobs.kt                                     (crear, T2)
    pages/ThumbFit.kt  pages/PageEditorViewModel.kt  pages/PageEditorScreen.kt   (crear, T3)
    files/FileNames.kt                                    (modificar, T1: suffixedName)
    files/SafeWrite.kt                                    (crear, T2)
    files/FileOps.kt  files/FileActions.kt                (modificar, T2)
    library/DocumentDao.kt                                (modificar, T2)
    library/SelectionBar.kt  library/FileDialogs.kt  library/LibraryViewModel.kt  library/LibraryScreen.kt   (modificar, T4)
    viewer/ViewerViewModel.kt  viewer/ViewerScreen.kt     (modificar, T4)
app/src/test/java/app/pdfbiblioteca/
    pages/PageEditsTest.kt  pages/PdfPagesTest.kt         (crear, T1)
    files/FileNamesTest.kt                                (modificar, T1)
    files/SafeWriteTest.kt                                (crear, T2)
    library/DocumentDaoTest.kt                            (modificar, T2)
    pages/ThumbFitTest.kt                                 (crear, T3)
```

Conteo de pruebas: 72 → **86** (T1) → **90** (T2) → **91** (T3) → 91 (T4).

---

### Tarea 1: Lógica de páginas y escritura con PdfBox

**Files:**
- Create: `app/src/main/java/app/pdfbiblioteca/pages/PageEdits.kt`, `app/src/main/java/app/pdfbiblioteca/pages/PdfPages.kt`
- Modify: `app/src/main/java/app/pdfbiblioteca/files/FileNames.kt`
- Test: `app/src/test/java/app/pdfbiblioteca/pages/PageEditsTest.kt` (5), `app/src/test/java/app/pdfbiblioteca/pages/PdfPagesTest.kt` (6), `app/src/test/java/app/pdfbiblioteca/files/FileNamesTest.kt` (+1) → total **84**

**Interfaces:**
- Produces:
  - `data class EditedPage(val source: Int, val rotation: Int = 0)`
  - `object PageEdits { initial(count); remove(pages, sources); rotate(pages, sources, degrees = 90); move(pages, from, to); only(pages, sources); isUnchanged(pages, originalCount) }`. Las selecciones son conjuntos de `source` (índice en el PDF original), que no cambian al reordenar.
  - `enum class PageError(val message: String) { Protected, Unreadable }`, `class PageException(val error: PageError, val fileName: String? = null) : Exception` con `userMessage`.
  - `object PdfPages { fun writeEdited(src: File, expectedCount: Int, pages: List<EditedPage>, out: OutputStream, tempDir: File); fun merge(sources: List<File>, out: OutputStream, tempDir: File): Int }`
  - `FileNames.suffixedName(name: String, label: String, taken: (String) -> Boolean): String` ("Doc.pdf", "editado" → "Doc (editado).pdf", "Doc (editado 2).pdf", …). `copyName` pasa a ser `suffixedName(name, "copia", taken)`.

- [ ] **Paso 1: pruebas que fallan.**

`app/src/test/java/app/pdfbiblioteca/pages/PageEditsTest.kt`:

```kotlin
package app.pdfbiblioteca.pages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageEditsTest {
    private val five = PageEdits.initial(5)

    @Test fun quitar_porPaginaOriginal() {
        assertEquals(listOf(0, 2, 4), PageEdits.remove(five, setOf(1, 3)).map { it.source })
    }

    @Test fun rotar_sumaYDaLaVuelta() {
        var p = five
        repeat(5) { p = PageEdits.rotate(p, setOf(2)) }
        assertEquals(90, p[2].rotation)
        assertEquals(0, p[0].rotation)
        assertEquals(270, PageEdits.rotate(five, setOf(0), degrees = -90)[0].rotation)
    }

    @Test fun mover_haciaAdelanteYAtras() {
        assertEquals(listOf(1, 2, 0, 3, 4), PageEdits.move(five, 0, 2).map { it.source })
        assertEquals(listOf(4, 0, 1, 2, 3), PageEdits.move(five, 4, 0).map { it.source })
        assertEquals(five, PageEdits.move(five, 1, 9))
    }

    @Test fun soloSeleccionadas_conservaOrdenYGiro() {
        val edited = PageEdits.rotate(PageEdits.move(five, 4, 0), setOf(4))
        assertEquals(listOf(EditedPage(4, 90), EditedPage(1)), PageEdits.only(edited, setOf(1, 4)))
    }

    @Test fun sinCambios() {
        assertTrue(PageEdits.isUnchanged(five, 5))
        assertFalse(PageEdits.isUnchanged(PageEdits.move(five, 0, 1), 5))
        assertFalse(PageEdits.isUnchanged(PageEdits.remove(five, setOf(4)), 5))
        var p = five
        repeat(4) { p = PageEdits.rotate(p, setOf(0)) }
        assertTrue(PageEdits.isUnchanged(p, 5))
    }
}
```

`app/src/test/java/app/pdfbiblioteca/pages/PdfPagesTest.kt`:

```kotlin
package app.pdfbiblioteca.pages

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfPagesTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var tempDir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext<Context>())
        tempDir = tmp.newFolder("pdfbox")
    }

    private fun addLabeledPage(doc: PDDocument, label: String) {
        val page = PDPage()
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, 12f)
            cs.newLineAtOffset(20f, 300f)
            cs.showText(label)
            cs.endText()
        }
    }

    private fun pdf(name: String, labels: List<String>, configure: (PDDocument) -> Unit = {}): File {
        val f = File(tmp.root, name)
        PDDocument().use { doc ->
            labels.forEach { addLabeledPage(doc, it) }
            configure(doc)
            doc.save(f)
        }
        return f
    }

    private fun texts(f: File): List<String> = PDDocument.load(f).use { d ->
        (1..d.numberOfPages).map { i -> PDFTextStripper().apply { startPage = i; endPage = i }.getText(d).trim() }
    }

    private fun write(src: File, count: Int, pages: List<EditedPage>): File {
        val out = File(tmp.root, "salida.pdf")
        out.outputStream().use { PdfPages.writeEdited(src, count, pages, it, tempDir) }
        return out
    }

    private fun expectError(error: PageError, block: () -> Unit) {
        try {
            block()
            fail("Se esperaba $error")
        } catch (e: PageException) {
            assertEquals(error, e.error)
        }
    }

    @Test fun reordenaYQuita() {
        val src = pdf("a.pdf", listOf("A1", "A2", "A3", "A4"))
        val out = write(src, 4, listOf(EditedPage(3), EditedPage(0), EditedPage(2)))
        assertEquals(listOf("A4", "A1", "A3"), texts(out))
    }

    @Test fun rotar_sumaAlGiroQueYaTenia() {
        val src = pdf("a.pdf", listOf("A1", "A2")) { it.getPage(1).rotation = 90 }
        val out = write(src, 2, listOf(EditedPage(0, 90), EditedPage(1, 270)))
        PDDocument.load(out).use {
            assertEquals(90, it.getPage(0).rotation)
            assertEquals(0, it.getPage(1).rotation)
        }
    }

    @Test fun arbolAnidado_conservaAtributosHeredados() {
        val src = pdf("anidado.pdf", listOf("A1", "A2", "A3")) { doc ->
            // Las páginas pasan a un nodo intermedio que les hereda MediaBox y Rotate.
            val root = doc.documentCatalog.cosObject.getDictionaryObject(COSName.PAGES) as COSDictionary
            val kids = root.getDictionaryObject(COSName.KIDS) as COSArray
            val mid = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.PAGES)
                setItem(COSName.PARENT, root)
                setItem(COSName.KIDS, kids)
                setInt(COSName.COUNT, kids.size())
                setItem(COSName.MEDIA_BOX, PDRectangle(0f, 0f, 300f, 400f).cosArray)
                setInt(COSName.ROTATE, 180)
            }
            for (i in 0 until kids.size()) {
                val page = kids.getObject(i) as COSDictionary
                page.setItem(COSName.PARENT, mid)
                page.removeItem(COSName.MEDIA_BOX)
                page.removeItem(COSName.ROTATE)
            }
            root.setItem(COSName.KIDS, COSArray().apply { add(mid) })
        }
        val out = write(src, 3, listOf(EditedPage(2), EditedPage(0, 90)))
        assertEquals(listOf("A3", "A1"), texts(out))
        PDDocument.load(out).use {
            assertEquals(300f, it.getPage(0).mediaBox.width)
            assertEquals(400f, it.getPage(0).mediaBox.height)
            assertEquals(180, it.getPage(0).rotation)
            assertEquals(270, it.getPage(1).rotation)
        }
    }

    @Test fun cantidadDistintaALaEsperada_falla() {
        val src = pdf("a.pdf", listOf("A1", "A2"))
        expectError(PageError.Unreadable) { write(src, 5, listOf(EditedPage(0))) }
    }

    @Test fun protegido_noSeEdita() {
        val src = pdf("p.pdf", listOf("A1")) { doc ->
            doc.protect(StandardProtectionPolicy("dueño", "", AccessPermission()).apply { encryptionKeyLength = 128 })
        }
        expectError(PageError.Protected) { write(src, 1, listOf(EditedPage(0))) }
    }

    @Test fun unir_enElOrdenDado() {
        val a = pdf("a.pdf", listOf("A1", "A2"))
        val b = pdf("b.pdf", listOf("B1"))
        val out = File(tmp.root, "unido.pdf")
        val count = out.outputStream().use { PdfPages.merge(listOf(b, a), it, tempDir) }
        assertEquals(3, count)
        assertEquals(listOf("B1", "A1", "A2"), texts(out))
    }
}
```

En `FileNamesTest.kt`, agregar:

```kotlin
    @Test fun suffixedName_buscaElPrimeroLibre() {
        val taken = setOf("Doc (editado).pdf")
        assertEquals("Doc (editado 2).pdf", FileNames.suffixedName("Doc.pdf", "editado") { it in taken })
        assertEquals("Doc (unido).pdf", FileNames.suffixedName("Doc.PDF", "unido") { false })
    }
```

- [ ] **Paso 2:** correr el comando: las pruebas nuevas no compilan (falta el código).

- [ ] **Paso 3: implementación.**

`app/src/main/java/app/pdfbiblioteca/pages/PageEdits.kt`:

```kotlin
package app.pdfbiblioteca.pages

/** Una página del resultado: su índice en el PDF original (base 0) y el giro extra en grados (0, 90, 180 o 270). */
data class EditedPage(val source: Int, val rotation: Int = 0)

/**
 * Operaciones puras sobre la lista editada. Cada una devuelve una lista nueva. Las selecciones son conjuntos de
 * `source`: no cambian al reordenar, porque una página original aparece a lo sumo una vez.
 */
object PageEdits {
    fun initial(count: Int): List<EditedPage> = List(count) { EditedPage(it) }

    fun remove(pages: List<EditedPage>, sources: Set<Int>): List<EditedPage> = pages.filter { it.source !in sources }

    fun rotate(pages: List<EditedPage>, sources: Set<Int>, degrees: Int = 90): List<EditedPage> =
        pages.map { if (it.source in sources) it.copy(rotation = (it.rotation + degrees).mod(360)) else it }

    /** Mueve la página de la posición [from] a la posición [to]. Posiciones fuera de rango: sin cambios. */
    fun move(pages: List<EditedPage>, from: Int, to: Int): List<EditedPage> {
        if (from == to || from !in pages.indices || to !in pages.indices) return pages
        val list = pages.toMutableList()
        list.add(to, list.removeAt(from))
        return list
    }

    /** Las páginas seleccionadas, en el orden y con el giro actuales (para extraer). */
    fun only(pages: List<EditedPage>, sources: Set<Int>): List<EditedPage> = pages.filter { it.source in sources }

    fun isUnchanged(pages: List<EditedPage>, originalCount: Int): Boolean =
        pages.size == originalCount && pages.withIndex().all { (i, p) -> p.source == i && p.rotation == 0 }
}
```

`app/src/main/java/app/pdfbiblioteca/pages/PdfPages.kt`:

```kotlin
package app.pdfbiblioteca.pages

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.File
import java.io.IOException
import java.io.OutputStream

enum class PageError(val message: String) {
    Protected("Este PDF está protegido: no se pueden editar sus páginas."),
    Unreadable("No se pudo leer el PDF: puede estar dañado."),
}

class PageException(val error: PageError, val fileName: String? = null) : Exception(error.message) {
    /** Con el nombre del archivo cuando se unen varios ("«X.pdf»: …"). */
    val userMessage: String get() = if (fileName == null) error.message else "«$fileName»: ${error.message}"
}

/** Escritura de PDFs con PdfBox. Bloqueante: llamar desde Dispatchers.IO. Los búferes de PdfBox van a archivos en [tempDir]. */
object PdfPages {
    /** Atributos que una página puede heredar de sus nodos padre en el árbol de páginas. */
    private val INHERITABLE = listOf(COSName.RESOURCES, COSName.MEDIA_BOX, COSName.CROP_BOX, COSName.ROTATE)

    /**
     * Escribe en [out] el PDF [src] con las páginas de [pages], en ese orden y con ese giro extra.
     * [expectedCount] es el número de páginas que vio el editor (PdfRenderer); si PdfBox cuenta otro, el archivo
     * no se entiende igual y no se toca. El árbol de páginas se rehace plano bajo la raíz, después de copiar a
     * cada página lo que heredaba (recursos, tamaño, giro) de nodos intermedios.
     */
    fun writeEdited(src: File, expectedCount: Int, pages: List<EditedPage>, out: OutputStream, tempDir: File) {
        require(pages.isNotEmpty()) { "Un PDF necesita al menos una página" }
        require(pages.map { it.source }.toSet().size == pages.size) { "Páginas repetidas" }
        load(src, tempDir).use { doc ->
            if (doc.numberOfPages != expectedCount) throw PageException(PageError.Unreadable)
            val originals = (0 until expectedCount).map { doc.getPage(it) }
            for (page in originals) materializeInherited(page.cosObject)
            val root = doc.documentCatalog.cosObject.getDictionaryObject(COSName.PAGES) as? COSDictionary
                ?: throw PageException(PageError.Unreadable)
            val kids = COSArray()
            for (p in pages) {
                val page = originals.getOrNull(p.source) ?: throw PageException(PageError.Unreadable)
                if (p.rotation != 0) page.rotation = (page.rotation + p.rotation).mod(360)
                page.cosObject.setItem(COSName.PARENT, root)
                kids.add(page.cosObject)
            }
            root.setItem(COSName.KIDS, kids)
            root.setInt(COSName.COUNT, pages.size)
            doc.save(out)
        }
    }

    /** Une [sources] en ese orden y escribe el resultado en [out]. Devuelve el número de páginas. */
    fun merge(sources: List<File>, out: OutputStream, tempDir: File): Int {
        require(sources.size >= 2) { "Se unen al menos dos PDFs" }
        val opened = ArrayList<PDDocument>()
        try {
            PDDocument(memory(tempDir)).use { dest ->
                val merger = PDFMergerUtility()
                for (f in sources) {
                    // Cada origen queda abierto hasta guardar: el resultado lee de ellos al escribirse.
                    val doc = try {
                        load(f, tempDir)
                    } catch (e: PageException) {
                        throw PageException(e.error, f.name)
                    }
                    opened += doc
                    merger.appendDocument(dest, doc)
                }
                val count = dest.numberOfPages
                dest.save(out)
                return count
            }
        } finally {
            opened.forEach { runCatching { it.close() } }
        }
    }

    private fun memory(tempDir: File): MemoryUsageSetting = MemoryUsageSetting.setupTempFileOnly().setTempDir(tempDir)

    /** Abre con PdfBox. Cifrado (con o sin contraseña de apertura) → Protected; ilegible → Unreadable. */
    private fun load(f: File, tempDir: File): PDDocument {
        val doc = try {
            PDDocument.load(f, memory(tempDir))
        } catch (e: InvalidPasswordException) {
            throw PageException(PageError.Protected)
        } catch (e: IOException) {
            throw PageException(PageError.Unreadable)
        }
        if (doc.isEncrypted) {
            doc.close()
            throw PageException(PageError.Protected)
        }
        return doc
    }

    private fun materializeInherited(page: COSDictionary) {
        for (key in INHERITABLE) {
            if (page.getDictionaryObject(key) != null) continue
            inherited(page, key)?.let { page.setItem(key, it) }
        }
    }

    /** Valor de [key] en el primer nodo padre que lo tenga (con un tope por si el árbol tiene un ciclo). */
    private fun inherited(page: COSDictionary, key: COSName): COSBase? {
        var node = page.getDictionaryObject(COSName.PARENT, COSName.P) as? COSDictionary
        var depth = 0
        while (node != null && depth < 64) {
            node.getDictionaryObject(key)?.let { return it }
            node = node.getDictionaryObject(COSName.PARENT, COSName.P) as? COSDictionary
            depth++
        }
        return null
    }
}
```

`FileNames.kt`: agregar `suffixedName` y hacer que `copyName` lo use (las pruebas existentes de `copyName` siguen igual):

```kotlin
    /** "Doc.pdf" → "Doc (copia).pdf", "Doc (copia 2).pdf", … el primero libre. */
    fun copyName(name: String, taken: (String) -> Boolean): String = suffixedName(name, "copia", taken)

    /** "Doc.pdf" + "editado" → "Doc (editado).pdf", "Doc (editado 2).pdf", … el primero libre. */
    fun suffixedName(name: String, label: String, taken: (String) -> Boolean): String {
        val base = name.removeSuffixIgnoreCase(".pdf")
        var n = 1
        while (true) {
            val candidate = if (n == 1) "$base ($label).pdf" else "$base ($label $n).pdf"
            if (!taken(candidate)) return candidate
            n++
        }
    }
```

- [ ] **Paso 4:** correr el comando completo: **84** pruebas, `BUILD SUCCESSFUL`.
  - Si `protegido_noSeEdita` falla al **crear** el PDF cifrado en Robolectric (no al editarlo), no se borra ni se cambia la prueba: se informa el error exacto como `DONE_WITH_CONCERNS`.
- [ ] **Paso 5:** commit `feat: lógica de edición de páginas y escritura con PdfBox`.

---

### Tarea 2: Guardado seguro — temporal, reemplazo, PDF nuevo e índice

**Files:**
- Create: `app/src/main/java/app/pdfbiblioteca/files/SafeWrite.kt`, `app/src/main/java/app/pdfbiblioteca/pages/PageJobs.kt`
- Modify: `files/FileOps.kt` (FileError nuevo + `FileStamp`), `files/FileActions.kt`, `library/DocumentDao.kt`, `PdfBibliotecaApp.kt`
- Test: `app/src/test/java/app/pdfbiblioteca/files/SafeWriteTest.kt` (2), `library/DocumentDaoTest.kt` (+2) → total **90**

**Interfaces:**
- Consumes: T1 (`PdfPages`, `EditedPage`, `PageException`, `FileNames.suffixedName`).
- Produces:
  - `data class FileStamp(val length: Long, val lastModified: Long)` con `FileStamp.of(file)`; `FileError.ChangedOutside`.
  - `SafeWrite.toTemp(dir: File, write: (OutputStream) -> Unit): File`.
  - `FileActions.replaceWith(path: String, temp: File, expected: FileStamp, pageCount: Int): FileError?` y `FileActions.addNew(temp: File, name: String, pageCount: Int): FileOpResult`.
  - `DocumentDao.updateAfterEdit(id, sizeBytes, modifiedAt, pageCount)` y `DocumentDao.insertFresh(doc): Long`.
  - `sealed interface JobResult { Ok(path); Failed(message) }` y `class PageJobs` con `replace`, `saveAsNew`, `merge`; `PdfBibliotecaApp.pageJobs`.

- [ ] **Paso 1: pruebas que fallan.**

`app/src/test/java/app/pdfbiblioteca/files/SafeWriteTest.kt`:

```kotlin
package app.pdfbiblioteca.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class SafeWriteTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun toTemp_escribeTodoAunqueElEscritorCierreElStream() {
        val t = SafeWrite.toTemp(tmp.root) { out ->
            out.write("hola".toByteArray())
            out.close() // PdfBox cierra el stream al guardar
        }
        assertTrue(t.name.startsWith(".pdfb-"))
        assertTrue(t.name.endsWith(".part"))
        assertEquals(tmp.root, t.parentFile)
        assertEquals("hola", t.readText())
    }

    @Test fun toTemp_siFallaNoDejaNada() {
        try {
            SafeWrite.toTemp(tmp.root) { out ->
                out.write(1)
                throw IOException("disco lleno")
            }
            fail("Se esperaba IOException")
        } catch (e: IOException) {
            assertEquals("disco lleno", e.message)
        }
        assertEquals(0, tmp.root.listFiles()!!.size)
    }
}
```

En `DocumentDaoTest.kt`, agregar (con `import org.junit.Assert.assertFalse` si falta):

```kotlin
    @Test fun updateAfterEdit_ajustaPaginaYConservaLaFila() = runBlocking {
        insert(doc("a.pdf"))
        val a = dao.byPath("/s/a.pdf")!!
        dao.setLastPage(a.id, 9)
        dao.setFavorite(listOf(a.id), true)
        dao.updateAfterEdit(a.id, sizeBytes = 50, modifiedAt = 2000, pageCount = 4)
        val b = dao.byPath("/s/a.pdf")!!
        assertEquals(a.id, b.id)
        assertEquals(3, b.lastPage)
        assertEquals(4, b.pageCount)
        assertEquals(50L, b.sizeBytes)
        assertEquals(2000L, b.modifiedAt)
        assertTrue(b.favorite)
    }

    @Test fun insertFresh_reemplazaLaFilaViejaDeEsaRuta() = runBlocking {
        insert(doc("a.pdf"))
        val old = dao.byPath("/s/a.pdf")!!
        dao.setFavorite(listOf(old.id), true)
        val id = dao.insertFresh(doc("a.pdf", size = 99))
        val now = dao.byPath("/s/a.pdf")!!
        assertEquals(id, now.id)
        assertTrue(now.id != old.id)
        assertFalse(now.favorite)
        assertEquals(99L, now.sizeBytes)
        assertEquals(1, dao.all().size)
    }
```

- [ ] **Paso 2:** correr el comando: no compila (falta el código).

- [ ] **Paso 3: implementación.**

`app/src/main/java/app/pdfbiblioteca/files/SafeWrite.kt`:

```kotlin
package app.pdfbiblioteca.files

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream

/** Escritura a un temporal que después se pone en su lugar con un solo rename. Bloqueante: llamar desde Dispatchers.IO. */
object SafeWrite {
    /**
     * Escribe con [write] un archivo oculto ".pdfb-N.part" en [dir] y lo sincroniza a disco. Devuelve el temporal:
     * quien llama lo renombra al destino (en la misma carpeta, así el cambio es un solo paso) o lo borra.
     * Si [write] falla, el temporal se borra y la excepción sigue. [write] puede cerrar el stream (PdfBox lo hace
     * al guardar): ese cierre solo vacía el búfer; el archivo se cierra después de sincronizarlo.
     */
    fun toTemp(dir: File, write: (OutputStream) -> Unit): File {
        val temp = File(dir, ".pdfb-${System.nanoTime()}.part")
        try {
            FileOutputStream(temp).use { file ->
                val buffered = BufferedOutputStream(file, 64 * 1024)
                write(KeepOpen(buffered))
                buffered.flush()
                file.fd.sync()
            }
            return temp
        } catch (t: Throwable) {
            temp.delete()
            throw t
        }
    }

    private class KeepOpen(out: OutputStream) : FilterOutputStream(out) {
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun close() = flush()
    }
}
```

`FileOps.kt`:
- En `enum class FileError`, después de `NoSpace`, agregar:
  `ChangedOutside("El archivo cambió mientras lo editabas. Vuelve a abrirlo e inténtalo otra vez."),`
- Al final del archivo:

```kotlin
/** Tamaño y fecha de un archivo, para saber si alguien lo cambió entre abrirlo y guardarlo. */
data class FileStamp(val length: Long, val lastModified: Long) {
    companion object {
        fun of(f: File) = FileStamp(f.length(), f.lastModified())
    }
}
```

`DocumentDao.kt`, agregar:

```kotlin
    /** Después de reemplazar el archivo por una versión editada: datos nuevos, misma fila; la página recordada no pasa del final. */
    @Query(
        "UPDATE documents SET sizeBytes = :sizeBytes, modifiedAt = :modifiedAt, pageCount = :pageCount, " +
            "lastPage = MIN(lastPage, :pageCount - 1) WHERE id = :id"
    )
    abstract suspend fun updateAfterEdit(id: Long, sizeBytes: Long, modifiedAt: Long, pageCount: Int)

    @Query("DELETE FROM documents WHERE path = :path")
    protected abstract suspend fun deleteAtPath(path: String)

    /** Inserta un archivo recién creado. Una fila vieja en esa ruta (de un archivo que ya no existe) se descarta. */
    @Transaction
    open suspend fun insertFresh(doc: Document): Long {
        deleteAtPath(doc.path)
        return insert(doc)
    }
```

`FileActions.kt`:
- En `copy`, cambiar `dao.insert(` por `dao.insertFresh(` (una fila vieja en la ruta de la copia ya no se hereda).
- Agregar:

```kotlin
    /**
     * Pone [temp] en lugar de [path] con un solo rename, si el archivo sigue como estaba al abrir el editor ([expected]).
     * Conserva la fila (favorito, colecciones); actualiza tamaño, fecha y páginas. Pase lo que pase, no queda el temporal.
     * Si la fila no se pudo actualizar no se deshace nada: la ruta no cambió y el próximo sync corrige tamaño y fecha.
     */
    suspend fun replaceWith(path: String, temp: File, expected: FileStamp, pageCount: Int): FileError? = locked {
        try {
            val file = File(path)
            when {
                !file.isFile -> FileError.NotFound
                FileStamp.of(file) != expected -> FileError.ChangedOutside
                !temp.renameTo(file) -> FileError.Failed
                else -> {
                    guarded("reemplazar $path") {
                        dao.byPath(path)?.let {
                            dao.updateAfterEdit(it.id, file.length(), (file.lastModified() / 1000) * 1000, pageCount)
                        }
                    }
                    touched(old = listOf(path), new = emptyList())
                    null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Reemplazar falló", e)
            FileError.Failed
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    /** Le da a [temp] el nombre [name] en su misma carpeta y agrega la fila. No pisa un archivo existente. Nunca deja el temporal. */
    suspend fun addNew(temp: File, name: String, pageCount: Int): FileOpResult = locked {
        try {
            val dst = File(temp.parentFile, name)
            when {
                dst.exists() -> FileOpResult.Failed(FileError.AlreadyExists)
                !temp.renameTo(dst) -> FileOpResult.Failed(FileError.Failed)
                else -> {
                    guarded("agregar ${dst.path}") {
                        val now = System.currentTimeMillis()
                        dao.insertFresh(
                            Document(
                                path = dst.path, name = dst.name, sizeBytes = dst.length(),
                                modifiedAt = (dst.lastModified() / 1000) * 1000,
                                addedAt = now, firstSeenAt = now, pageCount = pageCount,
                            )
                        )
                    }
                    touched(old = emptyList(), new = listOf(dst.path))
                    FileOpResult.Ok(dst.path)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Crear el PDF falló", e)
            FileOpResult.Failed(FileError.Failed)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }
```

`app/src/main/java/app/pdfbiblioteca/pages/PageJobs.kt`:

```kotlin
package app.pdfbiblioteca.pages

import android.util.Log
import app.pdfbiblioteca.PdfBibliotecaApp
import app.pdfbiblioteca.files.FileError
import app.pdfbiblioteca.files.FileNames
import app.pdfbiblioteca.files.FileOpResult
import app.pdfbiblioteca.files.FileStamp
import app.pdfbiblioteca.files.SafeWrite
import app.pdfbiblioteca.viewer.PdfText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream

sealed interface JobResult {
    data class Ok(val path: String) : JobResult
    data class Failed(val message: String) : JobResult
}

/**
 * Guardados de la edición de páginas. El PDF nuevo se escribe a un temporal en la carpeta destino, fuera del candado
 * del índice (puede tardar), y FileActions lo confirma (rename + fila) bajo el candado. Todo corre en NonCancellable:
 * si la pantalla se cierra, el trabajo termina igual y no deja temporales.
 */
class PageJobs(private val app: PdfBibliotecaApp) {

    /** Cambia el original por la versión editada. [stamp] es como estaba el archivo cuando se abrió el editor. */
    suspend fun replace(path: String, stamp: FileStamp, originalCount: Int, pages: List<EditedPage>): JobResult = job {
        val src = File(path)
        val dir = src.parentFile ?: return@job failed(FileError.NotFound)
        if (!src.isFile) return@job failed(FileError.NotFound)
        val temp = writeTemp(dir, src.length()) { PdfPages.writeEdited(src, originalCount, pages, it, tempDir()) }
        app.fileActions.replaceWith(path, temp, stamp, pages.size)?.let { failed(it) } ?: JobResult.Ok(path)
    }

    /** Guarda [pages] de [path] como un PDF nuevo llamado [name] en la misma carpeta ("Guardar como nuevo" y "Extraer"). */
    suspend fun saveAsNew(path: String, originalCount: Int, pages: List<EditedPage>, name: String): JobResult = job {
        val src = File(path)
        val dir = src.parentFile ?: return@job failed(FileError.NotFound)
        if (!src.isFile) return@job failed(FileError.NotFound)
        val clean = FileNames.sanitize(name) ?: return@job failed(FileError.InvalidName)
        if (File(dir, clean).exists()) return@job failed(FileError.AlreadyExists)
        val temp = writeTemp(dir, src.length()) { PdfPages.writeEdited(src, originalCount, pages, it, tempDir()) }
        commitNew(temp, clean, pages.size)
    }

    /** Une [paths] en ese orden en un PDF nuevo llamado [name], en la carpeta del primero. */
    suspend fun merge(paths: List<String>, name: String): JobResult = job {
        val sources = paths.map(::File)
        val dir = sources.first().parentFile ?: return@job failed(FileError.NotFound)
        sources.firstOrNull { !it.isFile }?.let { return@job JobResult.Failed("«${it.name}»: ${FileError.NotFound.message}") }
        val clean = FileNames.sanitize(name) ?: return@job failed(FileError.InvalidName)
        if (File(dir, clean).exists()) return@job failed(FileError.AlreadyExists)
        var count = 0
        val temp = writeTemp(dir, sources.sumOf { it.length() }) { count = PdfPages.merge(sources, it, tempDir()) }
        commitNew(temp, clean, count)
    }

    /** Nombre libre "X (label)" (sin ".pdf") en la carpeta de [path], para proponerlo en un diálogo. */
    suspend fun freeName(path: String, label: String): String = withContext(Dispatchers.IO) {
        val src = File(path)
        val dir = src.parentFile
        FileNames.suffixedName(src.name, label) { dir != null && File(dir, it).exists() }.removeSuffix(".pdf")
    }

    private suspend fun commitNew(temp: File, name: String, pageCount: Int): JobResult =
        when (val r = app.fileActions.addNew(temp, name, pageCount)) {
            is FileOpResult.Ok -> JobResult.Ok(r.path)
            is FileOpResult.Failed -> failed(r.error)
        }

    private class NoSpaceLeft : Exception()

    /** Revisa el espacio libre antes (aprox. el tamaño de los originales) y después de un fallo de escritura. */
    private fun writeTemp(dir: File, estimate: Long, write: (OutputStream) -> Unit): File {
        if (dir.usableSpace < estimate + SPACE_MARGIN) throw NoSpaceLeft()
        return try {
            SafeWrite.toTemp(dir, write)
        } catch (e: IOException) {
            if (dir.usableSpace < SPACE_MARGIN) throw NoSpaceLeft() else throw e
        }
    }

    private fun tempDir(): File = PdfText.tempDir(app).apply { mkdirs() }

    private fun failed(error: FileError) = JobResult.Failed(error.message)

    private suspend fun job(block: suspend () -> JobResult): JobResult = withContext(NonCancellable + Dispatchers.IO) {
        try {
            block()
        } catch (e: PageException) {
            JobResult.Failed(e.userMessage)
        } catch (e: NoSpaceLeft) {
            failed(FileError.NoSpace)
        } catch (e: OutOfMemoryError) {
            JobResult.Failed("El PDF es demasiado grande para editarlo en este teléfono.")
        } catch (e: Exception) {
            Log.w(TAG, "Guardar el PDF falló", e)
            JobResult.Failed("No se pudo guardar el PDF.")
        }
    }

    private companion object {
        const val TAG = "PageJobs"
        const val SPACE_MARGIN = 1L shl 20
    }
}
```

`PdfBibliotecaApp.kt`: agregar `val pageJobs: PageJobs by lazy { PageJobs(this) }` (import `app.pdfbiblioteca.pages.PageJobs`).

- [ ] **Paso 4:** correr el comando completo: **90** pruebas, `BUILD SUCCESSFUL`.
- [ ] **Paso 5:** commit `feat: guardado seguro de PDFs editados: temporal, reemplazo y PDF nuevo`.

---

### Tarea 3: Pantalla del editor de páginas (UI)

**Files:**
- Create: `app/src/main/java/app/pdfbiblioteca/pages/ThumbFit.kt`, `pages/PageEditorViewModel.kt`, `pages/PageEditorScreen.kt`
- Test: `app/src/test/java/app/pdfbiblioteca/pages/ThumbFitTest.kt` (1) → total **91**

**Interfaces:**
- Consumes: T1 (`PageEdits`, `EditedPage`), T2 (`PageJobs`, `JobResult`, `FileStamp`), `viewer.PdfSession` (`open`, `render`, `knownPageSize`, `pageCount`, `close`), `viewer.OpenResult`, `viewer.userMessage`, `viewer.SizedLruCache`.
- Produces: `@Composable fun PageEditorScreen(path: String, onClose: () -> Unit, onSaved: (String) -> Unit)`. T4 la llama desde `MainActivity`.

`ThumbFit.kt` (lógica pura) y su prueba:

```kotlin
package app.pdfbiblioteca.pages

data class FitSize(val width: Float, val height: Float)

object ThumbFit {
    /** Tamaño sin girar al que se dibuja una página de [w]×[h] para que, girada [rotation] grados, quepa en [boxW]×[boxH]. */
    fun unrotatedSize(w: Float, h: Float, rotation: Int, boxW: Float, boxH: Float): FitSize {
        val swap = rotation % 180 != 0
        val rw = if (swap) h else w
        val rh = if (swap) w else h
        val scale = minOf(boxW / rw, boxH / rh)
        return FitSize(w * scale, h * scale)
    }
}
```

```kotlin
package app.pdfbiblioteca.pages

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbFitTest {
    @Test fun vertical_giradaOcupaElAncho() {
        assertEquals(FitSize(50f, 100f), ThumbFit.unrotatedSize(100f, 200f, 0, 120f, 100f))
        assertEquals(FitSize(60f, 120f), ThumbFit.unrotatedSize(100f, 200f, 90, 120f, 100f))
        assertEquals(FitSize(60f, 120f), ThumbFit.unrotatedSize(100f, 200f, 270, 120f, 100f))
    }
}
```

Requisitos:

1. **`PageEditorViewModel(app: Application) : AndroidViewModel`**. Es **una sola instancia por Activity** (`viewModel { PageEditorViewModel(app) }`, sin `key`). Sobrevive a la rotación; `open`/`close` marcan el inicio y el fin de cada edición.
   - `state: StateFlow<EditorState>`:
     - `Idle`, `Loading`, `Error(message: String)`;
     - `Ready(name: String, originalCount: Int, pages: List<EditedPage>, selection: Set<Int>, canUndo: Boolean, changed: Boolean)`.
     - `name` es el nombre del archivo sin ".pdf" (`Formatters.displayName`). `changed = !PageEdits.isUnchanged(pages, originalCount)`.
   - `busy: StateFlow<String?>`: el texto del trabajo en curso ("Guardando…", "Extrayendo…") o null.
   - `messages: Flow<String>`: `Channel(BUFFERED).receiveAsFlow()`.
   - `saved: Flow<String>`: la ruta del resultado de "Reemplazar" o "Guardar como nuevo". Mismo tipo de `Channel`.
   - `open(path)`:
     - Si ya está abierto ese mismo `path` (por ejemplo, tras rotar la pantalla), no hace nada.
     - Si no, hace `close()` y carga en IO:
       - `FileStamp.of(File(path))`;
       - `PdfSession.open(app, Uri.fromFile(File(path)))`.
     - Si falla → `Error(OpenError.userMessage)`. Si sale bien → `Ready` con `PageEdits.initial(session.pageCount)`.
     - Como en `ViewerViewModel.open`: la apertura corre en `NonCancellable`, y una sesión que llega tarde (después de otro `open`/`close`) se cierra.
   - `close()`: cancela la carga, cierra la sesión, vacía el caché y el historial, y vuelve a `Idle`.
   - **Miniaturas:**
     - `cachedThumb(source, widthPx): Bitmap?` y `suspend fun thumbnail(source, widthPx): Bitmap?`;
     - usan `session.render` y un `SizedLruCache<Pair<Int, Int>, Bitmap>(Runtime.getRuntime().maxMemory() / 8)`;
     - un error o una sesión ya cerrada → null.
     - `pageSize(source): PageSize` → `session.knownPageSize(source)`.
   - **Edición.** Cada operación que cambia `pages` guarda antes la lista anterior en una pila de deshacer (`ArrayDeque`, máximo 50):
     - `toggle(source)`, `selectAll()`, `clearSelection()`: solo cambian la selección, sin historial.
     - `rotateSelected()`: rota las seleccionadas. La selección se mantiene.
     - `removeSelected()`:
       - si la selección cubre todas las páginas, no hace nada y manda el mensaje "Un PDF necesita al menos una página.";
       - si no, quita y limpia la selección.
     - `beginDrag()` guarda una entrada en el historial. `dragMove(from: Int, to: Int)` (posiciones) aplica `PageEdits.move` sin historial nuevo, para que un arrastre entero se deshaga de una vez.
     - `undo()`: restaura la lista anterior. Quita de la selección las páginas que ya no estén.
   - **Guardar.** Los tres corren en `viewModelScope.launch`, con `busy` puesto mientras dura. No hacen nada si ya hay otro en curso.
     - `replaceOriginal()` → `pageJobs.replace(path, stamp, originalCount, pages)`. Si sale bien, `saved.send(path)`.
     - `saveAsNew(name)` → `pageJobs.saveAsNew(...)`. Si sale bien, `saved.send(nuevaRuta)`.
     - `extractSelected(name)` → `pageJobs.saveAsNew(path, originalCount, PageEdits.only(pages, selection), name)`. Si sale bien, manda el mensaje "Se creó «nombre.pdf»" (`File(ruta).name`) y limpia la selección.
     - Un `JobResult.Failed` manda su `message`.
     - `suspend fun freeName(label: String): String` → `pageJobs.freeName(path, label)`.
   - `onCleared()` → `close()`.
2. **`PageEditorScreen(path, onClose, onSaved)`.**
   - **Ciclo de vida:**
     - `LaunchedEffect(path) { vm.open(path) }`;
     - `LaunchedEffect(Unit) { vm.saved.collect { vm.close(); onSaved(it) } }`.
     - Salir sin guardar llama a `vm.close()` y después a `onClose()`.
   - **Atrás** (`BackHandler`), en este orden:
     1. con `busy` → nada;
     2. con selección → `clearSelection()`;
     3. con `changed` → diálogo "¿Descartar los cambios?" con "Descartar" y "Seguir editando";
     4. si no, salir.
   - **`Loading`:** un `CircularProgressIndicator` centrado.
   - **`Error`:** el mensaje y el botón "Volver".
   - **Barra superior** (`TopAppBar`, con `statusBarsPadding` como el resto de la app):
     - flecha atrás (`Icons.AutoMirrored.Filled.ArrowBack`), que hace lo mismo que Atrás;
     - título: "Editar páginas" y debajo el nombre del documento (`bodySmall`, 1 línea, con elipsis). Con selección, el título es "N seleccionada(s)";
     - acciones: `TextButton("Deshacer", enabled = canUndo)` y `TextButton("Guardar", enabled = changed)`.
   - **Pista:** sin selección, una línea bajo la barra dice "Toca para seleccionar. Mantén presionado y arrastra para mover." (`bodySmall`, `onSurfaceVariant`).
   - **Barra inferior** (solo con selección; `Surface` `surfaceContainer` con `navigationBarsPadding`). Tiene `TextButton`s con ícono y texto:
     - "Rotar" (`Icons.Default.Refresh`);
     - "Quitar" (`Icons.Default.Delete`);
     - "Extraer" (sin ícono);
     - "Todas" (`selectAll`).
   - **Cuadrícula:** `LazyVerticalGrid(GridCells.Adaptive(104.dp))`, con `contentPadding` de 8 dp y `key = { it.source }`. Cada celda tiene:
     - un `Box` con `aspectRatio(0.75f)`, fondo `surfaceVariant` y esquinas de 8 dp. El borde es de 3 dp en `primary` si está seleccionada, o de 1 dp en `outlineVariant` si no;
     - la miniatura centrada y girada. Se mide con `BoxWithConstraints` y `ThumbFit.unrotatedSize(page.w, page.h, rotation, maxWidth, maxHeight)` (en px), y se dibuja con `Image(bitmap, Modifier.requiredSize(dw, dh).rotate(rotation))`. Mientras no hay bitmap, va un `Box` blanco del mismo tamaño;
     - la miniatura se pide con `produceState(vm.cachedThumb(source, px), source, px) { value = value ?: vm.thumbnail(source, px) }`, donde `px` es el ancho de la celda;
     - si está seleccionada, `Icons.Default.CheckCircle` (tinte `primary`) arriba a la derecha;
     - debajo, el número de posición (base 1), en `labelMedium`, centrado.
   - **Gestos (sobre la cuadrícula, no sobre cada celda).** Se usan dos `pointerInput(Unit)` en el `Modifier` de la cuadrícula, y los callbacks se leen con `rememberUpdatedState`:
     - `detectTapGestures(onTap = { itemAt(it)?.let { vm.toggle(it.key as Int) } })`;
     - `detectDragGesturesAfterLongPress`, con esta implementación de referencia:

```kotlin
// itemAt: el ítem visible que contiene el punto (coordenadas de la cuadrícula).
fun LazyGridState.itemAt(p: Offset): LazyGridItemInfo? = layoutInfo.visibleItemsInfo.firstOrNull {
    p.x >= it.offset.x && p.x < it.offset.x + it.size.width && p.y >= it.offset.y && p.y < it.offset.y + it.size.height
}

var draggingKey by remember { mutableStateOf<Int?>(null) }
var dragDelta by remember { mutableStateOf(Offset.Zero) } // dedo respecto al casillero actual del ítem arrastrado
val edgePx = with(LocalDensity.current) { 48.dp.toPx() }

Modifier.pointerInput(Unit) {
    detectDragGesturesAfterLongPress(
        onDragStart = { p ->
            gridState.itemAt(p)?.let {
                draggingKey = it.key as Int
                dragDelta = Offset.Zero
                beginDrag()
            }
        },
        onDrag = { change, amount ->
            val key = draggingKey ?: return@detectDragGesturesAfterLongPress
            change.consume()
            dragDelta += amount
            val info = gridState.layoutInfo
            val current = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@detectDragGesturesAfterLongPress
            val center = current.offset.toOffset() + Offset(current.size.width / 2f, current.size.height / 2f) + dragDelta
            val target = gridState.itemAt(center)
            if (target != null && target.key != key) {
                dragMove(current.index, target.index)
                // El ítem pasa al casillero del destino: se corrige el desplazamiento para que siga bajo el dedo.
                dragDelta += (current.offset - target.offset).toOffset()
            }
            // Desplazamiento automático cerca de los bordes.
            val scroll = when {
                center.y < info.viewportStartOffset + edgePx -> -20f
                center.y > info.viewportEndOffset - edgePx -> 20f
                else -> 0f
            }
            if (scroll != 0f) {
                val consumed = gridState.dispatchRawDelta(scroll)
                dragDelta += Offset(0f, consumed)
            }
        },
        onDragEnd = { draggingKey = null; dragDelta = Offset.Zero },
        onDragCancel = { draggingKey = null; dragDelta = Offset.Zero },
    )
}
```

     - En la celda arrastrada: `Modifier.zIndex(1f).graphicsLayer { translationX = dragDelta.x; translationY = dragDelta.y; scaleX = 1.05f; scaleY = 1.05f }`. Las demás celdas usan `Modifier.animateItem()`.
   - **Diálogo "Guardar"** (botón Guardar). Es un `AlertDialog` con título "Guardar cambios" y un texto con dos opciones (`ListItem` o filas tocables):
     - "Reemplazar original", con el subtítulo "El archivo se cambia por esta versión." → `vm.replaceOriginal()`;
     - "Guardar como nuevo", con el subtítulo "El original queda como está." → abre el diálogo de nombre (título "Guardar como nuevo", nombre propuesto `vm.freeName("editado")`, botón "Guardar") → `vm.saveAsNew(nombre)`.
     - `dismissButton` "Cancelar".
   - **"Extraer"** abre el diálogo de nombre (título "Extraer N página(s)", nombre propuesto `vm.freeName("extracto")`, botón "Extraer") → `vm.extractSelected(nombre)`.
   - **Diálogo de nombre:**
     - `OutlinedTextField` de una línea, con el texto seleccionado y foco al abrir (como `RenameDialog`);
     - si `FileNames.sanitize(texto) == null` y el texto no está vacío, el error es "El nombre no es válido.";
     - el botón de confirmar se deshabilita mientras el nombre no sea válido.
   - **Trabajo en curso:** mientras `busy != null`, se muestra un `Dialog` que no se puede cerrar (`DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)`). Es una `Card` con un `CircularProgressIndicator` y el texto de `busy`.
   - **Mensajes:** con `SnackbarHost`, recogiendo `vm.messages`.

- [ ] **Paso 1:** prueba de `ThumbFit` (falla), implementar `ThumbFit`, luego el VM y la pantalla.
- [ ] **Paso 2:** verificar con el comando completo: **91** pruebas, `BUILD SUCCESSFUL`.
- [ ] **Paso 3:** commit `feat: editor de páginas con rotar, quitar, reordenar, extraer y guardar`.

---

### Tarea 4: Entradas al editor, unir PDFs y reabrir el resultado

**Files:**
- Modify: `MainActivity.kt`, `viewer/ViewerViewModel.kt`, `viewer/ViewerScreen.kt`, `library/SelectionBar.kt`, `library/FileDialogs.kt`, `library/LibraryViewModel.kt`, `library/LibraryScreen.kt`

**Interfaces:**
- Consumes: T2 (`PdfBibliotecaApp.pageJobs`, `JobResult`), T3 (`PageEditorScreen`).

Requisitos:

1. **`MainActivity`:**
   - Estado nuevo `editPath: String?` (`mutableStateOf`), guardado en `onSaveInstanceState` con la clave `"edit_path"` y restaurado en `onCreate`.
   - Estado `openFresh: Boolean` (no se guarda).
   - Prioridad de pantallas: `editPath != null` → `PageEditorScreen`; si no, la biblioteca o el visor, como hoy.
   - `PageEditorScreen(path = editPath, onClose = { editPath = null }, onSaved = { saved -> editPath = null; openFresh = true; openUri = Uri.fromFile(File(saved)) })`. Al guardar se abre el resultado; Atrás desde ahí sigue la regla actual (vuelve a la biblioteca, o cierra la app si el visor venía de otra app).
   - `LibraryScreen(..., onEditPages = { editPath = it })`.
   - `ViewerScreen(uri, fresh = openFresh, onOpened = { openFresh = false }, onBack = …, onEditPages = { editPath = it })`.
2. **Visor:**
   - `ViewerViewModel.open(uri: Uri, fresh: Boolean = false)`. Con `fresh = true`:
     - no hace la salida temprana de "mismo uri";
     - descarta el estacionado de ese uri (`parked.evictIf { it == uri }`) en vez de reutilizarlo;
     - si el documento actual es ese uri, lo cierra (guardando antes la página con `flushPage`) en vez de estacionarlo.
     - Así se ve el archivo recién reemplazado aunque el aviso de `fileEvents` todavía no haya llegado.
   - `ViewerScreen(uri, fresh, onOpened, onBack, onEditPages)`: `LaunchedEffect(uri, fresh) { vm.open(uri, fresh); if (fresh) onOpened() }`.
   - En el menú ⋮ (`extraItems`), **primer ítem**, solo si `vm.currentPath() != null`: "Editar páginas". Hace `close()`, después `vm.close()` (estaciona el documento) y por último `onEditPages(path)`.
3. **Biblioteca, selección:**
   - `SelectionActions` gana `onEditPages: () -> Unit` y `onMerge: () -> Unit`.
   - En el menú ⋮ de `SelectionBar`:
     - con 1 seleccionado, "Editar páginas" (antes de "Renombrar…");
     - con 2 o más, "Unir…" (al principio).
   - "Editar páginas": `onEditPages(doc.path)` y limpia la selección.
4. **Unir:**
   - `LibraryViewModel.selectedInOrder(): List<Document>`: los seleccionados en el orden en que se tocaron (`_selection` es un `LinkedHashSet`; `retainSelection` debe conservar ese orden, usando `filterTo(LinkedHashSet())`).
   - `suspend fun mergeName(first: Document): String` → `pageJobs.freeName(first.path, "unido")`.
   - `fun merge(docs: List<Document>, name: String)`:
     - usa `runBatch` (que limpia la selección y muestra la barra de progreso);
     - llama a `pageJobs.merge(docs.map { it.path }, name)`;
     - mensaje "Se creó «X.pdf»" (`File(ruta).name`) o el `message` del fallo.
   - `MergeDialog(docs, initialName, onMerge: (List<Document>, String) -> Unit, onDismiss)` en `FileDialogs.kt`, un `AlertDialog` con título "Unir PDFs":
     - `OutlinedTextField` "Nombre del PDF nuevo", con la misma validación que el diálogo de nombre de T3;
     - debajo, "Orden:" y una `LazyColumn` (`heightIn(max = 280.dp)`). Cada fila tiene el nombre (1 línea, con elipsis) y `IconButton`s `KeyboardArrowUp`/`KeyboardArrowDown` para mover la fila (deshabilitados en los extremos);
     - una línea `bodySmall`: "Se guarda en la carpeta de «primer nombre»";
     - botones "Unir" (deshabilitado si el nombre no es válido) y "Cancelar".
   - El nombre inicial se pide con `mergeName` al abrir el diálogo. Mientras llega, el campo está vacío y deshabilitado.
5. **Errores no capturados (Defer D6 de la Fase 4).**
   - En `LibraryViewModel`: `private val safe = CoroutineExceptionHandler { _, e -> Log.w(TAG, "Error inesperado", e); _messages.trySend("Ocurrió un error inesperado.") }`.
   - Todos los `viewModelScope.launch` del VM pasan a ser `viewModelScope.launch(safe)`. `runBatch` además baja `_busyCount` en su `finally`, como hoy.

- [ ] **Paso 1:** implementar.
- [ ] **Paso 2:** verificar: comando completo, **91** pruebas, `BUILD SUCCESSFUL`.
- [ ] **Paso 3:** commit `feat: editar páginas desde el visor y la biblioteca, y unir PDFs`.

**Checklist manual en el dispositivo** (el orquestador la entrega con el APK):
1. Visor → ⋮ → "Editar páginas": aparecen las miniaturas. Atrás sin cambios vuelve al visor en la misma página, al instante.
2. Tocar selecciona; "Rotar" gira las miniaturas; "Quitar" las saca; "Deshacer" vuelve atrás paso a paso.
3. Mantener presionado y arrastrar mueve una página. En un PDF largo, al llevarla al borde la lista se desplaza.
4. Guardar → "Reemplazar original": se abre el PDF ya editado. En la biblioteca sigue siendo favorito y está en sus colecciones, con la miniatura nueva.
5. Guardar → "Guardar como nuevo": aparece "X (editado).pdf" y el original no cambia.
6. Seleccionar páginas → "Extraer": aparece "X (extracto).pdf" solo con esas páginas, en ese orden y con ese giro.
7. Biblioteca: seleccionar 2 o 3 PDFs → ⋮ → "Unir…", cambiar el orden con las flechas → "Unir": aparece el PDF nuevo con las páginas en ese orden.
8. Un PDF protegido con contraseña: avisa que no se puede editar y no cambia nada.
9. Con un PDF grande (100 o más páginas), editar y reemplazar: muestra "Guardando…" y termina sin cerrarse.
10. Abrir el PDF editado en otra app (por ejemplo, Drive o Archivos): se ve bien.

---

## Fuera de alcance de la Fase 5

- Editar PDFs abiertos desde otras apps como `content://`, sin ruta real.
- Editar PDFs cifrados (con o sin contraseña de apertura).
- Marcadores (índice) que apuntaban a páginas quitadas: quedan sin destino.
- Progreso con porcentaje: se muestra un indicador sin porcentaje.
- Deshacer después de guardar.
- Un PDF abierto con "Abrir con" mientras el editor está abierto: se muestra al salir del editor.
- Temporales ".pdfb-N.part" de un guardado cortado por cierre forzado del proceso: quedan ocultos en la carpeta.
