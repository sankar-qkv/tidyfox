package app.tidyfox.actions

import app.cash.turbine.test
import app.tidyfox.actions.photos.InMemoryJournal
import app.tidyfox.actions.photos.MutableClock
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.extensionOf
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

/**
 * Real files in a temporary "storage volume": every test checks the disk, not
 * just the journal.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class JournaledFileActionExecutorTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var volume: File
    private val journal = InMemoryJournal()
    private val index = InMemoryFileIndex()
    private val notifier = RecordingNotifier()
    private val clock = MutableClock(Instant.parse("2026-12-21T09:00:00Z"))
    private val originalTime = Instant.parse("2024-11-02T10:15:30Z")

    @Before
    fun setUp() {
        volume = temp.newFolder("emulated-0")
    }

    private fun executor(archiver: Archiver = ZipArchiver()): FileActionExecutor {
        val roots = FakeRoots(listOf(volume))
        return JournaledFileActionExecutor(
            journal = journal,
            index = index,
            roots = roots,
            archiver = archiver,
            notifier = notifier,
            purger = TrashPurger(journal, roots, clock),
            clock = clock,
            ioDispatcher = UnconfinedTestDispatcher(),
        )
    }

    private var nextId = 1L

    /** A real file with random bytes and a fixed modified time, registered in the index. */
    private fun file(relative: String, size: Int = 4096): FileItem {
        val f = File(volume, relative).apply {
            parentFile!!.mkdirs()
            writeBytes(Random(relative.hashCode()).nextBytes(size))
            setLastModified(originalTime.toEpochMilli())
        }
        return FileItem(
            id = nextId++, path = f.path, name = f.name, ext = extensionOf(f.name),
            folder = relative.substringBeforeLast('/', ""), sizeBytes = f.length(),
            dateModified = originalTime, indexStatus = IndexStatus.PENDING,
        ).also(index::put)
    }

    private fun snapshot(files: List<FileItem>) = files.associate { it.path to File(it.path).readBytes() }

    private suspend fun FileActionExecutor.done(plan: FilePlan) = (execute(plan, false) as ActionOutcome.Done).result

    // Rule: trash is Tidyfox/.trash/ in shared storage, with the original path in the journal.
    @Test
    fun trashMovesFilesIntoTheTrashFolderAndJournalsWhereTheyWere() = runTest {
        val a = file("Documents/Sem 1/a.pdf")

        val result = executor().done(FilePlan.pickedByHand(FileOperation.Trash, listOf(a)))

        val row = journal.batch(result.batchId).single()
        assertThat(row.state).isEqualTo(JournalState.APPLIED)
        assertThat(row.target).isEqualTo(JournalTarget.FILE)
        assertThat(row.beforePath).isEqualTo(a.path)
        assertThat(row.afterPath).startsWith(File(volume, "Tidyfox/.trash/${result.batchId}").path)
        assertThat(File(a.path).exists()).isFalse()
        assertThat(File(row.afterPath!!).exists()).isTrue()
        assertThat(index[a.id].isTrashed).isTrue()
        assertThat(notifier.paths).contains(a.path)
    }

    @Test
    fun undoingATrashBatchPutsEveryFileBackByteIdentical() = runTest {
        val files = listOf(file("a.pdf"), file("Notes/b.pptx"))
        val before = snapshot(files)
        val executor = executor()
        val batch = executor.done(FilePlan.pickedByHand(FileOperation.Trash, files))

        val undone = executor.undo(batch.batchId)

        assertThat(undone.succeeded).isEqualTo(2)
        before.forEach { (path, bytes) -> assertThat(File(path).readBytes()).isEqualTo(bytes) }
        assertThat(files.map { File(it.path).lastModified() }).containsExactly(originalTime.toEpochMilli(), originalTime.toEpochMilli())
        assertThat(journal.batch(batch.batchId).map { it.state }).containsExactly(JournalState.UNDONE, JournalState.UNDONE)
        assertThat(files.map { index[it.id].isTrashed }).containsExactly(false, false)
    }

    // The core promise: archive then undo leaves every file byte-identical at its original path.
    @Test
    fun archiveThenUndoLeavesEveryFileByteIdenticalAtItsOriginalPath() = runTest {
        val files = listOf(file("Sem1/DBMS/unit1.pdf", 10_000), file("Sem1/DBMS/unit2.pdf"), file("Sem1/OS/unit1.pdf", 1))
        val before = snapshot(files)
        val zip = File(volume, "Archive/DBMS-2024.zip")
        val executor = executor()

        val archived = executor.done(FilePlan.pickedByHand(FileOperation.Archive(zip.path), files))

        assertThat(archived.succeeded).isEqualTo(3)
        assertThat(zip.exists()).isTrue()
        assertThat(files.none { File(it.path).exists() }).isTrue()
        assertThat(files.map { index[it.id].isArchived }).containsExactly(true, true, true)
        // Two files called unit1.pdf share the zip under different names.
        assertThat(journal.batch(archived.batchId).map { it.archiveEntry }).containsExactly("unit1.pdf", "unit2.pdf", "unit1 (2).pdf")

        val undone = executor.undo(archived.batchId)

        assertThat(undone.succeeded).isEqualTo(3)
        before.forEach { (path, bytes) -> assertThat(File(path).readBytes()).isEqualTo(bytes) }
        assertThat(files.all { File(it.path).lastModified() == originalTime.toEpochMilli() }).isTrue()
        assertThat(zip.exists()).isFalse()
        assertThat(File(volume, "Tidyfox/.trash/${archived.batchId}/archive/DBMS-2024.zip").exists()).isTrue()
    }

    // Rule: an archive zip is verified before the originals are removed.
    @Test
    fun aZipThatFailsVerificationLeavesEveryOriginalWhereItWas() = runTest {
        val files = listOf(file("a.pdf", 50_000), file("b.pdf", 50_000))
        val before = snapshot(files)
        val zip = File(volume, "Archive/a.zip")

        val result = executor(CorruptingArchiver()).done(FilePlan.pickedByHand(FileOperation.Archive(zip.path), files))

        assertThat(result.succeeded).isEqualTo(0)
        assertThat(result.failed).isEqualTo(2)
        before.forEach { (path, bytes) -> assertThat(File(path).readBytes()).isEqualTo(bytes) }
        assertThat(zip.exists()).isFalse()
        assertThat(journal.batch(result.batchId).map { it.state }).containsExactly(JournalState.FAILED, JournalState.FAILED)
        assertThat(files.map { index[it.id].isArchived }).containsExactly(false, false)
    }

    @Test
    fun afterThePurgeAnArchiveIsStillUndoneFromTheZip() = runTest {
        val files = listOf(file("a.pdf", 20_000), file("Notes/b.docx"))
        val before = snapshot(files)
        val zip = File(volume, "Archive/old.zip")
        val executor = executor()
        val archived = executor.done(FilePlan.pickedByHand(FileOperation.Archive(zip.path), files))

        clock.now = clock.now.plus(Duration.ofDays(31))
        executor.purgeExpired()
        assertThat(File(volume, "Tidyfox/.trash/${archived.batchId}").exists()).isFalse()

        val undone = executor.undo(archived.batchId)

        assertThat(undone.succeeded).isEqualTo(2)
        before.forEach { (path, bytes) -> assertThat(File(path).readBytes()).isEqualTo(bytes) }
        assertThat(files.all { File(it.path).lastModified() == originalTime.toEpochMilli() }).isTrue()
    }

    // Rule: trash is purged after 30 days, and nothing else is ever removed.
    @Test
    fun thePurgeRemovesOnlyTrashOlderThanThirtyDays() = runTest {
        val executor = executor()
        val old = executor.done(FilePlan.pickedByHand(FileOperation.Trash, listOf(file("old.pdf"))))
        clock.now = clock.now.plus(Duration.ofDays(20))
        val recent = executor.done(FilePlan.pickedByHand(FileOperation.Trash, listOf(file("recent.pdf"))))
        val kept = file("Documents/keep.pdf")
        val ownFolderFile = File(volume, "Tidyfox/readme.txt").apply { writeText("not trash") }

        clock.now = clock.now.plus(Duration.ofDays(11))
        val removed = executor.purgeExpired()

        assertThat(removed).isEqualTo(1)
        assertThat(File(volume, "Tidyfox/.trash/${old.batchId}").exists()).isFalse()
        assertThat(File(volume, "Tidyfox/.trash/${recent.batchId}").exists()).isTrue()
        assertThat(File(kept.path).exists()).isTrue()
        assertThat(ownFolderFile.exists()).isTrue()
        assertThat(journal.batch(old.batchId).single().state).isEqualTo(JournalState.EXPIRED)
        assertThat(journal.batch(recent.batchId).single().state).isEqualTo(JournalState.APPLIED)
    }

    @Test
    fun trashLeftByAnEarlierInstallIsAgedByItsFolderTime() = runTest {
        val orphan = File(volume, "Tidyfox/.trash/from-old-install/1/x.pdf").apply { parentFile!!.mkdirs(); writeText("x") }
        orphan.parentFile!!.parentFile!!.setLastModified(clock.now.minus(Duration.ofDays(40)).toEpochMilli())

        executor().purgeExpired()

        assertThat(orphan.exists()).isFalse()
    }

    @Test
    fun moveAndRenameAreUndoneToTheExactPathAndName() = runTest {
        val a = file("Downloads/a.pdf")
        val b = file("Downloads/scan_001.pdf")
        val before = snapshot(listOf(a, b))
        val executor = executor()

        val moved = executor.done(FilePlan.pickedByHand(FileOperation.Move(File(volume, "Sem 1/DBMS").path), listOf(a)))
        val renamed = executor.done(FilePlan.pickedByHand(FileOperation.Rename(mapOf(b.id to "DBMS unit 3.pdf")), listOf(b)))

        assertThat(File(volume, "Sem 1/DBMS/a.pdf").exists()).isTrue()
        assertThat(File(volume, "Downloads/DBMS unit 3.pdf").exists()).isTrue()
        assertThat(index[a.id].folder).isEqualTo("Sem 1/DBMS")
        assertThat(index[b.id].name).isEqualTo("DBMS unit 3.pdf")

        executor.undo(moved.batchId)
        executor.undo(renamed.batchId)

        before.forEach { (path, bytes) -> assertThat(File(path).readBytes()).isEqualTo(bytes) }
        assertThat(index[a.id].path).isEqualTo(a.path)
        assertThat(index[b.id].path).isEqualTo(b.path)
    }

    @Test
    fun aMoveCanGiveANewNameAndUndoRestoresBoth() = runTest {
        val a = file("Android/media/com.whatsapp/DOC-20261127-WA0006.pdf")
        val before = snapshot(listOf(a))
        val executor = executor()
        val toDocuments = FileOperation.Move(File(volume, "Documents").path, mapOf(a.id to "Human Resource Management.pdf"))

        val batch = executor.done(FilePlan.pickedByHand(toDocuments, listOf(a)))

        assertThat(File(volume, "Documents/Human Resource Management.pdf").exists()).isTrue()
        assertThat(index[a.id].name).isEqualTo("Human Resource Management.pdf")
        assertThat(File(a.path).exists()).isFalse()

        executor.undo(batch.batchId)

        before.forEach { (path, bytes) -> assertThat(File(path).readBytes()).isEqualTo(bytes) }
        assertThat(index[a.id].path).isEqualTo(a.path)
    }

    @Test
    fun aMoveIsRefusedWhenTheNewNameIsBadOrTaken() = runTest {
        val a = file("Download/a.pdf")
        file("Documents/taken.pdf")
        fun plan(name: String) = FilePlan.pickedByHand(FileOperation.Move(File(volume, "Documents").path, mapOf(a.id to name)), listOf(a))

        assertThat(executor().execute(plan("../x.pdf"), false)).isInstanceOf(ActionOutcome.Refused::class.java)
        assertThat(executor().execute(plan("taken.pdf"), false)).isInstanceOf(ActionOutcome.Refused::class.java)
        assertThat(File(a.path).exists()).isTrue()
    }

    @Test
    fun undoNeverOverwritesAFileThatTookTheOriginalPlace() = runTest {
        val a = file("notes.pdf")
        val executor = executor()
        val batch = executor.done(FilePlan.pickedByHand(FileOperation.Trash, listOf(a)))
        File(a.path).writeText("a new file with the same name")

        executor.undo(batch.batchId)

        assertThat(File(a.path).readText()).isEqualTo("a new file with the same name")
        val restored = File(volume, "notes (1).pdf")
        assertThat(restored.length()).isEqualTo(a.sizeBytes)
        assertThat(journal.batch(batch.batchId).single().restoredPath).isEqualTo(restored.path)
    }

    // Safety model step 4: a crash mid-batch is settled from the disk.
    @Test
    fun reconcileSettlesRowsACrashLeftPending() = runTest {
        val done = file("done.pdf")
        val untouched = file("untouched.pdf")
        val trashDir = File(volume, "Tidyfox/.trash/crashed")
        fun pending(f: FileItem, n: Int) = JournalEntry(
            batchId = "crashed", type = ActionType.TRASH, target = JournalTarget.FILE, fileId = f.id,
            displayName = f.name, relativePath = "", beforePath = f.path, afterPath = File(trashDir, "$n/${f.name}").path,
            sizeBytes = f.sizeBytes, reason = ActionReason.PICKED_BY_HAND, state = JournalState.PENDING, createdAt = clock.now,
        )
        journal.insert(listOf(pending(done, 0), pending(untouched, 1)))
        // The crash came after the first file moved and before its row was updated.
        File(trashDir, "0").mkdirs()
        File(done.path).renameTo(File(trashDir, "0/done.pdf"))

        executor().reconcile()

        assertThat(journal.batch("crashed").map { it.state }).containsExactly(JournalState.APPLIED, JournalState.CANCELLED).inOrder()
        assertThat(index[done.id].isTrashed).isTrue()
        assertThat(index[untouched.id].isTrashed).isFalse()
    }

    @Test
    fun theExecutorChecksTheRulesItselfAndWritesNothingWhenRefused() = runTest {
        val private = file("Android/data/com.app/secret.pdf")

        val outcome = executor().execute(FilePlan.pickedByHand(FileOperation.Trash, listOf(private)), secondConfirmationGiven = true)

        assertThat(outcome).isInstanceOf(ActionOutcome.Refused::class.java)
        assertThat(journal.rows.value).isEmpty()
        assertThat(File(private.path).exists()).isTrue()
    }

    @Test
    fun appliedBatchesAreListedNewestFirst() = runTest {
        val executor = executor()
        val first = executor.done(FilePlan.pickedByHand(FileOperation.Trash, listOf(file("a.pdf"))))
        clock.now = clock.now.plusSeconds(60)
        val second = executor.done(FilePlan.pickedByHand(FileOperation.Archive(File(volume, "A.zip").path), listOf(file("b.pdf"))))

        executor.observeBatches().test {
            val batches = awaitItem()
            assertThat(batches.map { it.batchId }).containsExactly(second.batchId, first.batchId).inOrder()
            assertThat(batches.first().type).isEqualTo(ActionType.ARCHIVE)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun namesInOneZipNeverClash() {
        assertThat(uniqueNames(listOf("a.pdf", "A.pdf", "a.pdf", "notes"))).containsExactly("a.pdf", "A (2).pdf", "a (3).pdf", "notes").inOrder()
    }
}
