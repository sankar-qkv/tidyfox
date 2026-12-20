package app.tidyfox.core.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import app.tidyfox.core.db.journal.JournalDao
import app.tidyfox.core.db.journal.JournalEntity
import app.tidyfox.core.db.media.MediaDao
import app.tidyfox.core.db.media.MediaEntity
import app.tidyfox.core.db.scan.ScanStateDao
import app.tidyfox.core.db.scan.ScanStateEntity

/**
 * The app's single database. Every schema version is exported to
 * `core/db/schemas/` and committed; a version bump needs a migration and a
 * migration test, never a destructive fallback, because the database holds
 * the undo journal.
 *
 * Versions:
 * 1. media, scan_state (Phase 1)
 * 2. action_journal (Phase 2)
 */
@Database(
    entities = [
        MediaEntity::class,
        ScanStateEntity::class,
        JournalEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
    ],
)
internal abstract class TidyfoxDatabase : RoomDatabase() {

    abstract fun mediaDao(): MediaDao

    abstract fun scanStateDao(): ScanStateDao

    abstract fun journalDao(): JournalDao

    companion object {
        const val FILE_NAME = "tidyfox.db"

        fun create(context: Context): TidyfoxDatabase =
            Room.databaseBuilder(context.applicationContext, TidyfoxDatabase::class.java, FILE_NAME)
                .build()
    }
}
