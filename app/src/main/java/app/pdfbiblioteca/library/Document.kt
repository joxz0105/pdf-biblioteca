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
