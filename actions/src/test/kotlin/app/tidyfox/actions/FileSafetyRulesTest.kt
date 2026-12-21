package app.tidyfox.actions

import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.file.FileItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * One test (or more) per rule of the safety model that a plan can
 * break. The trash folder, archive verification and purge rules are covered
 * by JournaledFileActionExecutorTest; "not modified since" and logging by
 * source and resource tests.
 */
class FileSafetyRulesTest {

    private val internal = File("/storage/emulated/0")
    private val sdCard = File("/storage/1A2B-3C4D")
    private val roots = FakeRoots(listOf(internal, sdCard))
    private val nothingExists: (String) -> Boolean = { false }

    private fun check(plan: FilePlan, second: Boolean = false, exists: (String) -> Boolean = nothingExists) =
        FileSafetyRules.check(plan, roots, second, exists)

    private fun violations(plan: FilePlan, exists: (String) -> Boolean = nothingExists) =
        (check(plan, exists = exists) as FileSafetyVerdict.Refused).violations

    private fun trash(vararg files: FileItem) = FilePlan.pickedByHand(FileOperation.Trash, files.toList())

    @Test
    fun aPlainPlanIsAllowed() {
        assertThat(check(trash(fileItem(1), fileItem(2)))).isEqualTo(FileSafetyVerdict.Allowed)
    }

    @Test
    fun anEmptyPlanIsRefused() {
        assertThat(violations(trash())).containsExactly(FileSafetyViolation.EmptyPlan)
    }

    @Test
    fun aFileListedTwiceIsRefused() {
        assertThat(violations(trash(fileItem(1), fileItem(1)))).containsExactly(FileSafetyViolation.DuplicateEntries(setOf(1L)))
    }

    // Rule: never act on a favorite unless the user picked it by hand.
    @Test
    fun aSuggestedFavoriteIsRefusedButAHandPickedOneIsAllowed() {
        val favorite = fileItem(1, isFavorite = true)
        val suggested = FilePlan(FileOperation.Trash, listOf(PlannedFile(favorite, ActionReason.PICKED_BY_HAND, pickedByHand = false)))

        assertThat(violations(suggested)).containsExactly(FileSafetyViolation.FavoriteNotPickedByHand(setOf(1L)))
        assertThat(check(trash(favorite))).isEqualTo(FileSafetyVerdict.Allowed)
    }

    // Rule: a near-duplicate group always keeps at least one file.
    @Test
    fun removingEveryCopyIsRefusedButKeepingOneIsAllowed() {
        val group = FileKeepGroup(setOf(1, 2))
        val all = trash(fileItem(1), fileItem(2)).copy(keepGroups = listOf(group))

        assertThat(violations(all)).containsExactly(FileSafetyViolation.WouldRemoveEveryCopy(group))
        assertThat(check(all.only(setOf(1)))).isEqualTo(FileSafetyVerdict.Allowed)
    }

    @Test
    fun movingEveryCopyIsFineBecauseNothingIsRemoved() {
        val plan = FilePlan.pickedByHand(FileOperation.Move("/storage/emulated/0/Sem 1"), listOf(fileItem(1), fileItem(2)))
            .copy(keepGroups = listOf(FileKeepGroup(setOf(1, 2))))

        assertThat(check(plan)).isEqualTo(FileSafetyVerdict.Allowed)
    }

    // Rule: refuse batches over 500 files or 5 GB without a second confirmation.
    @Test
    fun fiveHundredFilesAreAllowedButFiveHundredAndOneNeedASecondConfirmation() {
        val exactly = trash(*(1L..500L).map { fileItem(it, sizeBytes = 1) }.toTypedArray())
        val over = trash(*(1L..501L).map { fileItem(it, sizeBytes = 1) }.toTypedArray())

        assertThat(check(exactly)).isEqualTo(FileSafetyVerdict.Allowed)
        assertThat(check(over)).isEqualTo(FileSafetyVerdict.NeedsSecondConfirmation(501, 501))
        assertThat(check(over, second = true)).isEqualTo(FileSafetyVerdict.Allowed)
    }

    @Test
    fun overFiveGigabytesNeedsASecondConfirmation() {
        assertThat(check(trash(fileItem(1, sizeBytes = 5_000_000_000)))).isEqualTo(FileSafetyVerdict.Allowed)
        assertThat(check(trash(fileItem(1, sizeBytes = 5_000_000_001))))
            .isEqualTo(FileSafetyVerdict.NeedsSecondConfirmation(1, 5_000_000_001))
    }

    @Test
    fun aSecondConfirmationNeverOverridesARefusal() {
        assertThat(check(trash(), second = true)).isInstanceOf(FileSafetyVerdict.Refused::class.java)
    }

    // Rule: never touch system folders or another app's private folders (Android/data, Android/obb).
    @Test
    fun filesInOtherAppsPrivateFoldersAreRefusedWhateverTheCase() {
        val data = fileItem(1, path = "/storage/emulated/0/Android/data/com.app/a.pdf")
        val obb = fileItem(2, path = "/storage/1A2B-3C4D/android/OBB/com.game/b.pdf")

        assertThat(violations(trash(data, obb))).containsExactly(
            FileSafetyViolation.ProtectedLocation(setOf(data.path, obb.path)),
        )
    }

    @Test
    fun filesOutsideSharedStorageAreRefused() {
        val system = fileItem(1, path = "/system/etc/hosts.txt")

        assertThat(violations(trash(system))).containsExactly(FileSafetyViolation.ProtectedLocation(setOf(system.path)))
    }

    @Test
    fun aDestinationInAProtectedFolderOrTheTrashIsRefused() {
        val intoData = FilePlan.pickedByHand(FileOperation.Move("/storage/emulated/0/Android/data/com.x"), listOf(fileItem(1)))
        val intoTrash = FilePlan.pickedByHand(FileOperation.Archive("/storage/emulated/0/Tidyfox/.trash/a.zip"), listOf(fileItem(1)))

        assertThat(violations(intoData).single()).isInstanceOf(FileSafetyViolation.ProtectedLocation::class.java)
        assertThat(violations(intoTrash).single()).isInstanceOf(FileSafetyViolation.ProtectedLocation::class.java)
    }

    @Test
    fun filesAlreadyTrashedOrArchivedAreRefused() {
        assertThat(violations(trash(fileItem(1, isTrashed = true), fileItem(2, isArchived = true))))
            .containsExactly(FileSafetyViolation.NotInPlace(setOf(1L, 2L)))
    }

    @Test
    fun filesFromAPickedFolderAreReadOnly() {
        val picked = fileItem(1, path = "content://com.android.externalstorage.documents/tree/x/document/y")

        assertThat(violations(trash(picked))).containsExactly(FileSafetyViolation.PickedFolderIsReadOnly(setOf(1L)))
    }

    @Test
    fun anArchiveMustBeANewZip() {
        val notZip = FilePlan.pickedByHand(FileOperation.Archive("/storage/emulated/0/Archive/a.tar"), listOf(fileItem(1)))
        val taken = FilePlan.pickedByHand(FileOperation.Archive("/storage/emulated/0/Archive/a.zip"), listOf(fileItem(1)))

        assertThat(violations(notZip)).containsExactly(FileSafetyViolation.NotAZip("/storage/emulated/0/Archive/a.tar"))
        assertThat(violations(taken) { it.endsWith("a.zip") })
            .containsExactly(FileSafetyViolation.DestinationTaken(setOf("/storage/emulated/0/Archive/a.zip")))
    }

    @Test
    fun aMoveNeverOverwritesAndNeverMergesTwoFilesIntoOne() {
        val a = fileItem(1, path = "/storage/emulated/0/A/notes.pdf")
        val b = fileItem(2, path = "/storage/emulated/0/B/Notes.pdf")
        val move = FilePlan.pickedByHand(FileOperation.Move("/storage/emulated/0/Sem 1"), listOf(a, b))

        val violation = violations(move).single() as FileSafetyViolation.DestinationTaken
        assertThat(violation.paths).hasSize(2)
    }

    @Test
    fun aMoveToAnotherVolumeIsRefused() {
        val move = FilePlan.pickedByHand(FileOperation.Move("/storage/1A2B-3C4D/Sem 1"), listOf(fileItem(1)))

        assertThat(violations(move)).containsExactly(FileSafetyViolation.OtherVolume(setOf(1L)))
    }

    @Test
    fun renamesNeedValidVisibleNamesThatAreFree() {
        val names = listOf("", " spaced", ".hidden", "a/b", "x".repeat(256))
        names.forEach { name ->
            val plan = FilePlan.pickedByHand(FileOperation.Rename(mapOf(1L to name)), listOf(fileItem(1)))
            assertThat(violations(plan).single()).isInstanceOf(FileSafetyViolation.InvalidName::class.java)
        }
        val ok = FilePlan.pickedByHand(FileOperation.Rename(mapOf(1L to "DBMS unit 3.pdf")), listOf(fileItem(1)))
        assertThat(check(ok)).isEqualTo(FileSafetyVerdict.Allowed)
        assertThat(violations(ok) { true }.single()).isInstanceOf(FileSafetyViolation.DestinationTaken::class.java)
    }
}
