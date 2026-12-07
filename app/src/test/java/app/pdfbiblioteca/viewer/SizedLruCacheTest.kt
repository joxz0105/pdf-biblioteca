package app.pdfbiblioteca.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SizedLruCacheTest {

    private fun cache(max: Long) = SizedLruCache<String, String>(max) { it.length.toLong() }

    @Test fun putYGet() {
        val c = cache(10)
        c.put("a", "123")
        assertEquals("123", c.get("a"))
        assertEquals(3L, c.size)
    }

    @Test fun expulsaElMenosUsado() {
        val c = cache(6)
        c.put("a", "111")
        c.put("b", "222")
        c.get("a")           // "a" pasa a ser el más reciente
        c.put("c", "333")    // tamaño 9 > 6: sale "b"
        assertTrue(c.containsKey("a"))
        assertFalse(c.containsKey("b"))
        assertTrue(c.containsKey("c"))
        assertEquals(6L, c.size)
    }

    @Test fun reemplazarAjustaTamano() {
        val c = cache(10)
        c.put("a", "12345")
        c.put("a", "12")
        assertEquals(2L, c.size)
    }

    @Test fun trimToYClear() {
        val c = cache(10)
        c.put("a", "111")
        c.put("b", "222")
        c.trimTo(3)
        assertNull(c.get("a"))
        assertEquals("222", c.get("b"))
        c.clear()
        assertEquals(0L, c.size)
        assertNull(c.get("b"))
    }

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
}
