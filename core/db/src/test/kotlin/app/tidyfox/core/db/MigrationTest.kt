package app.tidyfox.core.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Upgrading must never lose the file index or the journal. Each test builds
 * the old schema from `core/db/schemas/`, fills it, and migrates it.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = RuntimeEnvironment.getApplication().getDatabasePath("migration-test.db"),
        driver = AndroidSQLiteDriver(),
        databaseClass = TidyfoxDatabase::class,
    )

    @Test
    fun version1To2KeepsIndexedFilesAndAddsTheJournal() {
        helper.createDatabase(1).use { db ->
            db.execSQL(
                """
                INSERT INTO media (id, uri, relative_path, display_name, mime_type, media_type, size_bytes,
                    date_added, date_modified, date_taken, width, height, bucket, is_favorite, is_trashed)
                VALUES (7, 'content://media/external_primary/images/media/7', 'DCIM/Camera/', 'IMG_7.jpg',
                    'image/jpeg', 'IMAGE', 1234, 1, 2, 3, 4000, 3000, 'CAMERA', 1, 0)
                """.trimIndent(),
            )
            db.execSQL(
                "INSERT INTO scan_state (volume_name, media_store_version, last_generation, last_full_scan_at) " +
                    "VALUES ('external_primary', 'v1', 42, 1000)",
            )
        }

        helper.runMigrationsAndValidate(2).use { db ->
            assertThat(db.firstRow("SELECT display_name, size_bytes, is_favorite FROM media WHERE id = 7"))
                .containsExactly("IMG_7.jpg", "1234", "1").inOrder()
            assertThat(db.firstRow("SELECT last_generation FROM scan_state")).containsExactly("42")
            assertThat(db.firstRow("SELECT COUNT(*) FROM action_journal")).containsExactly("0")
        }
    }

    private fun SQLiteConnection.firstRow(sql: String): List<String> = prepare(sql).use { statement ->
        assertThat(statement.step()).isTrue()
        (0 until statement.getColumnCount()).map { statement.getText(it) }
    }
}
