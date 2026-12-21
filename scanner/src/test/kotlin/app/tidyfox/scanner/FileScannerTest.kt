package app.tidyfox.scanner

import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.scanner.access.FileAccess
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class FileScannerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val index = InMemoryFileIndex()
    private val access = FakeAccess(FileAccess.ALL_FILES)
    private val picked = PickedFolder("content://docs/tree/notes", "root", "Notes")
    private val tree = MapDocumentTree(mapOf("root" to listOf(TreeNode("n1", "n1.pdf", false, 5, 0))))

    private fun scanner(roots: FakeRoots) = FileScanner(
        index = index,
        roots = roots,
        accessChecker = access,
        walker = FileWalker(),
        pickedWalker = PickedFolderWalker(tree),
        clock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC),
        ioDispatcher = UnconfinedTestDispatcher(),
    )

    private fun stamp(path: String) = FileStamp(path, path.substringAfterLast('/'), "pdf", "", 1, Instant.EPOCH)

    @Test
    fun aRescanWithNoChangesWritesNothing() = runTest {
        val volume = temp.newFolder("vol")
        volume.write("Docs/a.pdf"); volume.write("Docs/b.pptx")
        val scanner = scanner(FakeRoots(listOf(volume)))

        val first = scanner.scan()
        val writesAfterFirst = index.scansApplied
        val second = scanner.scan()

        assertThat(first.added).isEqualTo(2)
        assertThat(second.filesSeen).isEqualTo(2)
        assertThat(listOf(second.added, second.changed, second.removed)).containsExactly(0, 0, 0)
        assertThat(index.scansApplied).isEqualTo(writesAfterFirst)
    }

    @Test
    fun picksUpNewChangedAndDeletedFiles() = runTest {
        val volume = temp.newFolder("vol")
        val a = volume.write("a.pdf", "one")
        val b = volume.write("b.pdf")
        val scanner = scanner(FakeRoots(listOf(volume)))
        scanner.scan()
        val idOfA = index.findByPath(a.path)!!.id

        a.writeText("changed"); a.setLastModified(1_800_000_000_000)
        b.delete()
        volume.write("c.pdf")
        val result = scanner.scan()

        assertThat(listOf(result.added, result.changed, result.removed)).containsExactly(1, 1, 1).inOrder()
        assertThat(index.findByPath(a.path)!!.id).isEqualTo(idOfA)
        assertThat(index.findByPath(a.path)!!.sizeBytes).isEqualTo(7)
        assertThat(index.paths).containsExactly(a.path, volume.resolve("c.pdf").path)
    }

    @Test
    fun filesOnAVolumeThatIsNotMountedAreKept() = runTest {
        val internal = temp.newFolder("internal")
        val sdCard = temp.newFolder("sd")
        internal.write("a.pdf"); sdCard.write("b.pdf")
        val roots = FakeRoots(listOf(internal, sdCard))
        scanner(roots).scan()

        roots.mounted = listOf(internal)
        scanner(roots).scan()

        assertThat(index.paths).contains(sdCard.resolve("b.pdf").path)
    }

    @Test
    fun trashedFilesAreNeverRemovedByAScan() = runTest {
        val volume = temp.newFolder("vol")
        index.add(stamp(volume.path + "/Tidyfox/.trash/x/1/old.pdf"), trashed = true)

        scanner(FakeRoots(listOf(volume))).scan()

        assertThat(index.paths).contains(volume.path + "/Tidyfox/.trash/x/1/old.pdf")
    }

    @Test
    fun allFilesAccessReplacesPickedFolderRows() = runTest {
        val volume = temp.newFolder("vol")
        index.add(stamp(picked.documentPrefix + "n1"))

        scanner(FakeRoots(listOf(volume))).scan()

        assertThat(index.paths.filter { it.startsWith("content://") }).isEmpty()
    }

    @Test
    fun pickedFoldersOnlyShowWhatIsStillGranted() = runTest {
        access.access = FileAccess.PICKED_FOLDERS
        access.folders = listOf(picked)
        index.add(stamp("/storage/emulated/0/Docs/old.pdf"))
        index.add(stamp("content://docs/tree/revoked/document/r.pdf"))

        val result = scanner(FakeRoots(emptyList())).scan()

        assertThat(index.paths).containsExactly(picked.documentPrefix + "n1")
        assertThat(result.access).isEqualTo(FileAccess.PICKED_FOLDERS)
    }

    @Test
    fun withNoAccessNothingChanges() = runTest {
        access.access = FileAccess.NONE
        index.add(stamp("/storage/emulated/0/a.pdf"))

        scanner(FakeRoots(listOf(temp.newFolder("vol")))).scan()

        assertThat(index.paths).containsExactly("/storage/emulated/0/a.pdf")
    }
}
