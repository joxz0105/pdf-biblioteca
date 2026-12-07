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
