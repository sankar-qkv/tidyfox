package app.tidyfox.core.db.group

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.tidyfox.core.db.file.FileEntity

/**
 * One group or home card (Phase 7): a subject, a near-duplicate set or an
 * old-and-forgotten group. [kind] and [status] are stored as text.
 */
@Entity(tableName = "file_group")
internal data class FileGroupEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "auto_label") val autoLabel: String,
    @ColumnInfo(name = "user_label") val userLabel: String?,
    @ColumnInfo(name = "date_from") val dateFrom: Long?,
    @ColumnInfo(name = "date_to") val dateTo: Long?,
    @ColumnInfo(name = "bytes") val bytes: Long,
    @ColumnInfo(name = "status") val status: String,
)

/** A file's membership in a group, with the reason shown next to it. */
@Entity(
    tableName = "group_member",
    primaryKeys = ["group_id", "file_id"],
    foreignKeys = [
        ForeignKey(entity = FileGroupEntity::class, parentColumns = ["id"], childColumns = ["group_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = FileEntity::class, parentColumns = ["id"], childColumns = ["file_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("file_id")],
)
internal data class GroupMemberEntity(
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "file_id") val fileId: Long,
    @ColumnInfo(name = "score") val score: Float,
    @ColumnInfo(name = "reason") val reason: String,
)
