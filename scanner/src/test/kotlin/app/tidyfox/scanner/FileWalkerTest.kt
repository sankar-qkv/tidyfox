package app.tidyfox.scanner

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant

class FileWalkerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun walk() = FileWalker().walk(temp.root)

    @Test
    fun listsEveryFileWithItsFolderSizeAndTime() {
        temp.root.write("Documents/Sem 1/DBMS.pdf", "12345", modifiedSeconds = 1_731_000_000)
        temp.root.write("notes.txt", "ab")

        val found = walk().associateBy { it.name }

        assertThat(found.keys).containsExactly("DBMS.pdf", "notes.txt")
        with(found.getValue("DBMS.pdf")) {
            assertThat(folder).isEqualTo("Documents/Sem 1")
            assertThat(ext).isEqualTo("pdf")
            assertThat(sizeBytes).isEqualTo(5)
            assertThat(dateModified).isEqualTo(Instant.ofEpochSecond(1_731_000_000))
            assertThat(path).isEqualTo(temp.root.resolve("Documents/Sem 1/DBMS.pdf").path)
        }
        assertThat(found.getValue("notes.txt").folder).isEmpty()
    }

    @Test
    fun skipsHiddenFilesAndFoldersIncludingTidyfoxTrash() {
        temp.root.write(".hidden/a.pdf")
        temp.root.write("Tidyfox/.trash/batch/1/b.pdf")
        temp.root.write("Docs/.nomedia")
        temp.root.write("Docs/c.pdf")

        assertThat(walk().map { it.name }).containsExactly("c.pdf")
    }

    @Test
    fun neverEntersOtherAppsPrivateFoldersWhateverTheCase() {
        temp.root.write("Android/data/com.app/secret.pdf")
        temp.root.write("Android/obb/com.game/main.obb")
        temp.root.write("android/DATA/com.other/x.pdf")
        temp.root.write("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/assignment.pdf")

        assertThat(walk().map { it.name }).containsExactly("assignment.pdf")
    }

    @Test
    fun stopsWhenCancelled() {
        repeat(5) { temp.root.write("d$it/f.pdf") }

        assertThat(FileWalker().walk(temp.root) { true }).isEmpty()
    }

    @Test
    fun aDeepTreeIsListedCompletelyInParallel() {
        repeat(20) { a -> repeat(10) { b -> temp.root.write("d$a/e$b/f.pdf") } }
        temp.root.write("d0/e0/.hidden/g.pdf")

        val found = FileWalker(parallelism = 8).walk(temp.root)

        assertThat(found).hasSize(200)
        assertThat(found.map { it.path }.toSet()).hasSize(200)
    }
}
