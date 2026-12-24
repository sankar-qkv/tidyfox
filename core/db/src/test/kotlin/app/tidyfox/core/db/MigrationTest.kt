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

    @Test
    fun version2To3KeepsPhotoJournalRowsAndAddsTheDocumentTables() {
        helper.createDatabase(2).use { db ->
            db.execSQL(
                """
                INSERT INTO action_journal (id, batch_id, type, media_id, uri, display_name, relative_path,
                    after_display_name, after_relative_path, size_bytes, reason, state, created_at, applied_at, undone_at)
                VALUES (3, 'batch-1', 'TRASH', 7, 'content://media/external_primary/images/media/7', 'IMG_7.jpg',
                    'DCIM/Camera/', NULL, NULL, 1234, 'PICKED_BY_HAND', 'APPLIED', 1000, 2000, NULL)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(3).use { db ->
            assertThat(db.firstRow("SELECT target, media_id, uri, state, applied_at FROM action_journal WHERE id = 3"))
                .containsExactly("MEDIA", "7", "content://media/external_primary/images/media/7", "APPLIED", "2000")
                .inOrder()
            // File rows have no MediaStore id or URI.
            db.execSQL(
                """
                INSERT INTO action_journal (batch_id, type, target, media_id, uri, file_id, display_name, relative_path,
                    before_path, after_path, size_bytes, reason, state, created_at)
                VALUES ('batch-2', 'ARCHIVE', 'FILE', NULL, NULL, 5, 'a.pdf', 'Documents', '/s/Documents/a.pdf',
                    '/s/Tidyfox/.trash/batch-2/1/a.pdf', 10, 'PICKED_BY_HAND', 'PENDING', 3000)
                """.trimIndent(),
            )
            assertThat(db.firstRow("SELECT COUNT(*) FROM action_journal WHERE target = 'FILE'")).containsExactly("1")
            for (table in listOf("file", "doc", "chunk", "chunk_fts", "chunk_vec", "doc_vec", "file_group", "group_member")) {
                assertThat(db.firstRow("SELECT COUNT(*) FROM $table")).containsExactly("0")
            }
        }
    }

    @Test
    fun version1MigratesStraightToTheLatest() {
        helper.createDatabase(1).use { db ->
            db.execSQL(
                "INSERT INTO scan_state (volume_name, media_store_version, last_generation, last_full_scan_at) " +
                    "VALUES ('external_primary', 'v1', 42, 1000)",
            )
        }

        helper.runMigrationsAndValidate(5).use { db ->
            assertThat(db.firstRow("SELECT last_generation FROM scan_state")).containsExactly("42")
        }
    }

    @Test
    fun version3To4KeepsExtractedTextAndAddsTitleColumns() {
        helper.createDatabase(3).use { db ->
            db.execSQL(
                """
                INSERT INTO file (id, path, name, ext, folder, size_bytes, date_modified, content_hash, index_status,
                    is_favorite, is_archived, is_trashed)
                VALUES (5, '/s/Documents/a.pdf', 'a.pdf', 'pdf', 'Documents', 10, 1000, NULL, 'TEXT', 0, 0, 0)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO doc (file_id, page_count, has_text_layer, ocr_pages, title, key_phrases, language, summary,
                    char_count, extractor_version, extracted_at, extract_millis)
                VALUES (5, 3, 1, '', 'DBMS notes', NULL, NULL, NULL, 42, 1, 2000, 30)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(4).use { db ->
            assertThat(db.firstRow("SELECT title, page_count, extractor_version FROM doc WHERE file_id = 5"))
                .containsExactly("DBMS notes", "3", "1").inOrder()
            assertThat(db.firstRow("SELECT title_source IS NULL, title_candidates IS NULL FROM doc WHERE file_id = 5"))
                .containsExactly("1", "1").inOrder()
        }
    }

    @Test
    fun version4To5GivesEveryFileAFreshReadCount() {
        helper.createDatabase(4).use { db ->
            db.execSQL(
                """
                INSERT INTO file (id, path, name, ext, folder, size_bytes, date_modified, content_hash, index_status,
                    is_favorite, is_archived, is_trashed)
                VALUES (5, '/s/Documents/a.pdf', 'a.pdf', 'pdf', 'Documents', 10, 1000, NULL, 'FAILED', 0, 0, 0)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(5).use { db ->
            assertThat(db.firstRow("SELECT index_status, read_attempts FROM file WHERE id = 5"))
                .containsExactly("FAILED", "0").inOrder()
        }
    }

    @Test
    fun version5To6KeepsFilesAndAddsAnEmptyNoteTable() {
        helper.createDatabase(5).use { db ->
            db.execSQL(
                """
                INSERT INTO file (id, path, name, ext, folder, size_bytes, date_modified, content_hash, index_status,
                    is_favorite, is_archived, is_trashed, read_attempts)
                VALUES (5, '/s/Documents/a.pdf', 'a.pdf', 'pdf', 'Documents', 10, 1000, NULL, 'DONE', 0, 0, 0, 0)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(6).use { db ->
            assertThat(db.firstRow("SELECT name FROM file WHERE id = 5")).containsExactly("a.pdf")
            assertThat(db.firstRow("SELECT COUNT(*) FROM file_note")).containsExactly("0")
        }
    }

    private fun SQLiteConnection.firstRow(sql: String): List<String> = prepare(sql).use { statement ->
        assertThat(statement.step()).isTrue()
        (0 until statement.getColumnCount()).map { statement.getText(it) }
    }
}
