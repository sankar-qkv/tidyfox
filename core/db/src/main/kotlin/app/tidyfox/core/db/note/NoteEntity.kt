package app.tidyfox.core.db.note

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import app.tidyfox.core.db.file.FileEntity
import app.tidyfox.core.db.index.DocEntity

/**
 * What Tidyfox asked about a file and what the user answered. The row
 * follows its file through renames, moves, trash and undo, and goes when the
 * file does.
 */
@Entity(
    tableName = "file_note",
    foreignKeys = [
        ForeignKey(entity = FileEntity::class, parentColumns = ["id"], childColumns = ["file_id"], onDelete = ForeignKey.CASCADE),
    ],
)
internal data class NoteEntity(
    @PrimaryKey
    @ColumnInfo(name = "file_id") val fileId: Long,
    /** When it arrived; null once the user answered or waved the question away. */
    @ColumnInfo(name = "noticed_at") val noticedAt: Long?,
    /** The day the user may be done with it, in days since 1970. */
    @ColumnInfo(name = "keep_until") val keepUntil: Long?,
    /** The file's modified time when that day was set. */
    @ColumnInfo(name = "modified_when_set") val modifiedWhenSet: Long?,
    @ColumnInfo(name = "is_reminded") val isReminded: Boolean,
    /** The user prefers the name it has. */
    @ColumnInfo(name = "keeps_name") val keepsName: Boolean,
)

internal data class NotedRow(
    @Embedded val file: FileEntity,
    @Embedded(prefix = "doc_") val doc: DocEntity?,
    @Embedded(prefix = "note_") val note: NoteEntity,
)
