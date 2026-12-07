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
