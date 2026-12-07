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

/**
 * Compara el índice guardado con lo que hay en el dispositivo. La identidad de un documento es su ruta.
 * Un documento se borra solo si MediaStore no lo lista y su archivo no existe (cubre la ventana entre
 * renombrar/mover y el re-escaneo de MediaStore).
 * `exists` (opcional) solo se consulta para rutas listadas que aún no están indexadas (altas nuevas) y
 * para las indexadas que MediaStore ya no lista; las ya indexadas y listadas no tocan el disco.
 */
object LibrarySync {
    fun plan(existing: List<Document>, scanned: List<ScannedPdf>, now: Long, exists: ((String) -> Boolean)? = null): SyncPlan {
        val firstSync = existing.isEmpty()
        val byPath = existing.associateBy { it.path }
        val seen = HashSet<String>(scanned.size * 2)
        val inserts = ArrayList<Document>()
        val updates = ArrayList<Document>()
        for (s in scanned) {
            if (s.path in seen) continue
            val old = byPath[s.path]
            if (old == null && exists != null && !exists(s.path)) continue
            seen.add(s.path)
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
        val deleteIds = existing.filter { it.path !in seen && (exists == null || !exists(it.path)) }.map { it.id }
        return SyncPlan(inserts, updates, deleteIds)
    }
}
