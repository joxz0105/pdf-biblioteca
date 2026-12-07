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
        assertEquals("contenido", File(dest, "a.pdf").readText())
    }

    @Test fun rename_soloMayusculas_dejaUnSoloArchivoConElContenido() {
        val a = pdf(tmp.root, "a.pdf", "A")
        val r = FileOps.rename(a.path, "A.pdf")
        assertEquals(FileOpResult.Ok(File(tmp.root, "A.pdf").path), r)
        assertEquals(listOf("A.pdf"), tmp.root.list()!!.toList())
        assertEquals("A", File(tmp.root, "A.pdf").readText())
    }

    @Test fun move_aCarpetaInexistente_noTocaElOrigen() {
        val a = pdf(tmp.root, "a.pdf", "A")
        val r = FileOps.move(a.path, File(tmp.root, "no-existe").path)
        assertEquals(FileOpResult.Failed(FileError.FolderNotFound), r)
        assertEquals("A", a.readText())
    }

    @Test fun copy_aCarpetaInexistente_noTocaElOrigen() {
        val a = pdf(tmp.root, "a.pdf", "A")
        val r = FileOps.copy(a.path, File(tmp.root, "no-existe").path)
        assertEquals(FileOpResult.Failed(FileError.FolderNotFound), r)
        assertEquals("A", a.readText())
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
