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
}
