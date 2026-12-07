package app.pdfbiblioteca.viewer

/** LRU limitado por tamaño total (p. ej. bytes de bitmaps). Thread-safe. */
class SizedLruCache<K : Any, V : Any>(
    private val maxSize: Long,
    private val sizeOf: (V) -> Long,
) {
    private val map = LinkedHashMap<K, V>(16, 0.75f, true)

    var size: Long = 0
        private set

    @Synchronized fun get(key: K): V? = map[key]

    @Synchronized fun containsKey(key: K): Boolean = map.containsKey(key)

    @Synchronized fun put(key: K, value: V) {
        map.put(key, value)?.let { size -= sizeOf(it) }
        size += sizeOf(value)
        trimTo(maxSize)
    }

    @Synchronized fun trimTo(target: Long) {
        val it = map.entries.iterator()
        while (size > target && it.hasNext()) {
            val e = it.next()
            size -= sizeOf(e.value)
            it.remove()
        }
    }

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

    @Synchronized fun clear() {
        map.clear()
        size = 0
    }
}
