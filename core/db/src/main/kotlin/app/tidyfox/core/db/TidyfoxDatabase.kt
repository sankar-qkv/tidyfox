package app.tidyfox.core.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import app.tidyfox.core.db.file.FileDao
import app.tidyfox.core.db.file.FileEntity
import app.tidyfox.core.db.group.FileGroupEntity
import app.tidyfox.core.db.group.GroupDao
import app.tidyfox.core.db.group.GroupMemberEntity
import app.tidyfox.core.db.index.ChunkEntity
import app.tidyfox.core.db.index.ChunkFtsEntity
import app.tidyfox.core.db.index.ChunkVecEntity
import app.tidyfox.core.db.index.DocEntity
import app.tidyfox.core.db.index.DocVecEntity
import app.tidyfox.core.db.index.SearchDao
import app.tidyfox.core.db.index.TextDao
import app.tidyfox.core.db.journal.JournalDao
import app.tidyfox.core.db.journal.JournalEntity
import app.tidyfox.core.db.note.NoteDao
import app.tidyfox.core.db.note.NoteEntity
import app.tidyfox.core.db.photo.MediaDao
import app.tidyfox.core.db.photo.MediaEntity
import app.tidyfox.core.db.photo.ScanStateDao
import app.tidyfox.core.db.photo.ScanStateEntity

/**
 * The app's single database. Every schema version is exported to
 * `core/db/schemas/` and committed; a version bump needs a migration and a
 * migration test, never a destructive fallback, because the database holds
 * the undo journal.
 *
 * Versions:
 * 1. media, scan_state.
 * 2. action_journal.
 * 3. Documents: file, doc, chunk, chunk_fts, chunk_vec, doc_vec,
 *    file_group, group_member; action_journal gains file rows (target,
 *    file_id, paths, sha256) and archive. media and scan_state stay for the
 *    v1.1 photo module.
 * 4. doc gains title_source and title_candidates, for preview cards.
 * 5. file gains read_attempts, so a read cut short by the system is retried.
 * 6. file_note: new downloads to ask about, keep-until days and kept names.
 */
@Database(
    entities = [
        MediaEntity::class,
        ScanStateEntity::class,
        JournalEntity::class,
        FileEntity::class,
        DocEntity::class,
        ChunkEntity::class,
        ChunkFtsEntity::class,
        ChunkVecEntity::class,
        DocVecEntity::class,
        FileGroupEntity::class,
        GroupMemberEntity::class,
        NoteEntity::class,
    ],
    version = 6,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
    ],
)
internal abstract class TidyfoxDatabase : RoomDatabase() {

    abstract fun mediaDao(): MediaDao

    abstract fun scanStateDao(): ScanStateDao

    abstract fun journalDao(): JournalDao

    abstract fun fileDao(): FileDao

    abstract fun textDao(): TextDao

    abstract fun searchDao(): SearchDao

    abstract fun groupDao(): GroupDao

    abstract fun noteDao(): NoteDao

    companion object {
        const val FILE_NAME = "tidyfox.db"

        fun create(context: Context): TidyfoxDatabase =
            Room.databaseBuilder(context.applicationContext, TidyfoxDatabase::class.java, FILE_NAME)
                .build()
    }
}
