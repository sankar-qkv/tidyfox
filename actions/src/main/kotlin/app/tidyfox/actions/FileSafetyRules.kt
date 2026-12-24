package app.tidyfox.actions

import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.common.withSlashes
import app.tidyfox.core.model.file.ProtectedFolders
import java.io.File

/** A reason a plan cannot run as it stands. Each says which files, so review can show it. */
sealed interface FileSafetyViolation {
    /** Nothing is selected. */
    data object EmptyPlan : FileSafetyViolation

    /** The same file appears more than once. */
    data class DuplicateEntries(val ids: Set<Long>) : FileSafetyViolation

    /** A favorite was suggested rather than picked by the user. */
    data class FavoriteNotPickedByHand(val ids: Set<Long>) : FileSafetyViolation

    /** The file is already in the trash or in an archive. */
    data class NotInPlace(val ids: Set<Long>) : FileSafetyViolation

    /** Found through a picked folder; those are read-only until all-files access is given. */
    data class PickedFolderIsReadOnly(val ids: Set<Long>) : FileSafetyViolation

    /**
     * A file or destination is somewhere Tidyfox never touches: a system
     * folder, another app's private folder (Android/data, Android/obb), or
     * Tidyfox's own trash.
     */
    data class ProtectedLocation(val paths: Set<String>) : FileSafetyViolation

    /** Every copy in a near-duplicate group would go; one must stay. */
    data class WouldRemoveEveryCopy(val group: FileKeepGroup) : FileSafetyViolation

    /** A new name is empty, hidden, too long or has a character a file name cannot have. */
    data class InvalidName(val names: Set<String>) : FileSafetyViolation

    /** Two files would end up at the same place, or a file already exists there. Nothing is ever overwritten. */
    data class DestinationTaken(val paths: Set<String>) : FileSafetyViolation

    /** A move to another storage volume would be a copy, not a move; v1.0 does not do that. */
    data class OtherVolume(val ids: Set<Long>) : FileSafetyViolation

    /** An archive must be a .zip file. */
    data class NotAZip(val path: String) : FileSafetyViolation
}

sealed interface FileSafetyVerdict {
    data object Allowed : FileSafetyVerdict

    /** Safe, but big enough that the user must confirm a second time. */
    data class NeedsSecondConfirmation(val fileCount: Int, val totalBytes: Long) : FileSafetyVerdict

    data class Refused(val violations: List<FileSafetyViolation>) : FileSafetyVerdict
}

/**
 * The rules every document plan passes before any file is touched. They live
 * here, in the only module that can change files, so no screen, analyzer or
 * command can skip them. The executor checks them again right before it runs.
 */
object FileSafetyRules {

    private const val MAX_NAME_BYTES = 255
    private val forbiddenInNames = charArrayOf('/', '\\', '\u0000')

    fun check(
        plan: FilePlan,
        roots: StorageRoots,
        secondConfirmationGiven: Boolean,
        exists: (String) -> Boolean = { File(it).exists() },
    ): FileSafetyVerdict {
        val violations = buildList {
            if (plan.items.isEmpty()) add(FileSafetyViolation.EmptyPlan)

            val ids = plan.items.map { it.file.id }
            val repeated = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            if (repeated.isNotEmpty()) add(FileSafetyViolation.DuplicateEntries(repeated))

            val files = plan.items.map { it.file }
            plan.items.filter { it.file.isFavorite && !it.pickedByHand }.idSet()
                .ifNotEmpty { add(FileSafetyViolation.FavoriteNotPickedByHand(it)) }
            files.filter { it.isTrashed || it.isArchived }.mapTo(LinkedHashSet()) { it.id }
                .ifNotEmpty { add(FileSafetyViolation.NotInPlace(it)) }

            val picked = files.filter { it.isPickedFolderFile }
            picked.mapTo(LinkedHashSet()) { it.id }.ifNotEmpty { add(FileSafetyViolation.PickedFolderIsReadOnly(it)) }
            val onDisk = files - picked.toSet()

            val protected = LinkedHashSet<String>()
            onDisk.map { it.path }.filterTo(protected) { isProtected(it, roots) }
            destinationsToCheck(plan).filterTo(protected) { isProtected(it, roots) }
            protected.ifNotEmpty { add(FileSafetyViolation.ProtectedLocation(it)) }

            if (plan.removesFiles) {
                val planned = ids.toSet()
                plan.keepGroups
                    .filter { group -> group.memberIds.isNotEmpty() && planned.containsAll(group.memberIds) }
                    .forEach { add(FileSafetyViolation.WouldRemoveEveryCopy(it)) }
            }

            addAll(operationViolations(plan, onDisk.map { it.id }.toSet(), roots, exists))
        }
        if (violations.isNotEmpty()) return FileSafetyVerdict.Refused(violations)

        return if (BatchLimits.needsSecondConfirmation(plan.fileCount, plan.totalBytes) && !secondConfirmationGiven) {
            FileSafetyVerdict.NeedsSecondConfirmation(plan.fileCount, plan.totalBytes)
        } else {
            FileSafetyVerdict.Allowed
        }
    }

    /** The destination folder or zip a plan writes to, when it has one. */
    private fun destinationsToCheck(plan: FilePlan): List<String> = when (val op = plan.operation) {
        is FileOperation.Archive -> listOf(op.zipPath)
        is FileOperation.Move -> listOf(op.toFolder)
        FileOperation.Trash, is FileOperation.Rename -> emptyList()
    }

    private fun operationViolations(
        plan: FilePlan,
        onDiskIds: Set<Long>,
        roots: StorageRoots,
        exists: (String) -> Boolean,
    ): List<FileSafetyViolation> {
        val items = plan.items.filter { it.file.id in onDiskIds }
        return when (val op = plan.operation) {
            FileOperation.Trash -> emptyList()
            is FileOperation.Archive -> buildList {
                if (!op.zipPath.endsWith(".zip", ignoreCase = true)) add(FileSafetyViolation.NotAZip(op.zipPath))
                if (exists(op.zipPath)) add(FileSafetyViolation.DestinationTaken(setOf(op.zipPath)))
            }
            is FileOperation.Move -> buildList {
                val volume = roots.volumeOf(op.toFolder)
                items.filter { roots.volumeOf(it.file.path) != volume }.idSet()
                    .ifNotEmpty { add(FileSafetyViolation.OtherVolume(it)) }
                op.newNames.values.filterTo(LinkedHashSet()) { !isValidName(it) }.ifNotEmpty { add(FileSafetyViolation.InvalidName(it)) }
                val targets = items.map { File(op.toFolder, op.nameOf(it.file)).path }
                takenTargets(targets, exists).ifNotEmpty { add(FileSafetyViolation.DestinationTaken(it)) }
            }
            is FileOperation.Rename -> buildList {
                val names = items.map { op.newNames[it.file.id].orEmpty() }
                names.filterTo(LinkedHashSet()) { !isValidName(it) }.ifNotEmpty { add(FileSafetyViolation.InvalidName(it)) }
                val targets = items.map { File(File(it.file.path).parentFile, op.newNames[it.file.id].orEmpty()).path }
                takenTargets(targets, exists).ifNotEmpty { add(FileSafetyViolation.DestinationTaken(it)) }
            }
        }
    }

    /** Targets two files share, plus targets where something already exists. */
    private fun takenTargets(targets: List<String>, exists: (String) -> Boolean): Set<String> {
        val shared = targets.groupingBy { it.lowercase() }.eachCount().filterValues { it > 1 }.keys
        return targets.filterTo(LinkedHashSet()) { it.lowercase() in shared || exists(it) }
    }

    /**
     * A path is protected when it is on no storage volume (a system folder),
     * inside another app's private folder, or inside Tidyfox's trash.
     */
    internal fun isProtected(path: String, roots: StorageRoots): Boolean {
        val volume = roots.volumeOf(path) ?: return true
        val relative = path.withSlashes().removePrefix(volume.path.withSlashes())
        return ProtectedFolders.contains(relative) || TrashFolder.contains(path)
    }

    internal fun isValidName(name: String): Boolean =
        name.isNotBlank() &&
            name.trim() == name &&
            !name.startsWith(".") &&
            name.none { it in forbiddenInNames } &&
            name.toByteArray(Charsets.UTF_8).size <= MAX_NAME_BYTES

    private fun List<PlannedFile>.idSet(): Set<Long> = mapTo(LinkedHashSet()) { it.file.id }

    private inline fun <T> Set<T>.ifNotEmpty(block: (Set<T>) -> Unit) {
        if (isNotEmpty()) block(this)
    }
}
