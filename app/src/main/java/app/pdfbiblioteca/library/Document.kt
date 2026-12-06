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
