package app.tidyfox.core.db.journal

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalState

/**
 * The undo journal: one row per action on one file. Dates are epoch
 * milliseconds. Enums are stored by name, so reordering them never changes
 * what an old row means.
 *
 * The guide sketches `before` and `after` as JSON; separate columns hold the
 * same path and name, and stay queryable.
 */
@Entity(
    tableName = "action_journal",
    indices = [
        Index("batch_id"),
        Index("state"),
    ],
)
internal data class JournalEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "batch_id") val batchId: String,
    @ColumnInfo(name = "type") val type: ActionType,
    @ColumnInfo(name = "media_id") val mediaId: Long,
    @ColumnInfo(name = "uri") val uri: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "after_display_name") val afterDisplayName: String?,
    @ColumnInfo(name = "after_relative_path") val afterRelativePath: String?,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "reason") val reason: ActionReason,
    @ColumnInfo(name = "state") val state: JournalState,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "applied_at") val appliedAt: Long?,
    @ColumnInfo(name = "undone_at") val undoneAt: Long?,
)
