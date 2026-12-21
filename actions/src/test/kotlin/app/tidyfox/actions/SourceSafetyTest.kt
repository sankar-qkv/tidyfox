package app.tidyfox.actions

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Guards the safety model in the source itself. It reads every production
 * Kotlin file in the repository, so a new module is covered the moment it is
 * added:
 * - nothing can delete a file for good, except the 30-day trash purge;
 * - only the actions module can change, move, archive or trash a file;
 * - nothing outside the app shell logs at all, so file contents cannot reach a log.
 */
class SourceSafetyTest {

    private val repoRoot: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private val sources: List<Pair<String, String>> = repoRoot.walkTopDown()
        .onEnter { dir -> dir.name !in setOf("build", ".gradle", ".git", "build-logic", ".kotlin") }
        .filter { it.isFile && it.extension == "kt" && "${File.separator}src${File.separator}main${File.separator}" in it.path }
        .map { it.relativeTo(repoRoot).invariantSeparatorsPath to it.readText() }
        .toList()

    private fun hits(apis: List<String>, allowed: (String) -> Boolean): List<String> = sources
        .filterNot { (path, _) -> allowed(path) }
        .flatMap { (path, text) -> apis.filter { it in text }.map { "$path uses $it" } }

    @Test
    fun theSourceTreeWasFound() {
        assertWithMessage("expected to find production sources under $repoRoot")
            .that(sources.map { it.first })
            .containsAtLeast(PURGER, "actions/src/main/kotlin/app/tidyfox/actions/JournaledFileActionExecutor.kt")
    }

    @Test
    fun nothingButTheTrashPurgeCanDeleteAFileForGood() {
        val deleting = listOf(
            "createDeleteRequest",
            "contentResolver.delete(",
            "resolver.delete(",
            "deleteRecursively(",
            "Files.delete(",
            "Files.deleteIfExists(",
            "deleteOnExit(",
            ".delete()",
        )
        assertWithMessage("Files go to the trash; only $PURGER removes trash after 30 days")
            .that(hits(deleting) { it == PURGER }).isEmpty()
    }

    @Test
    fun onlyTheActionsModuleChangesFiles() {
        val writing = listOf(
            "createTrashRequest",
            "createWriteRequest",
            "createFavoriteRequest",
            "Files.move(",
            "Files.copy(",
            ".renameTo(",
            "FileOutputStream(",
            ".outputStream(",
            "writeBytes(",
            "writeText(",
            "Files.write",
            "ZipOutputStream",
            "createDirectories(",
            ".mkdir",
            "setLastModified(",
            "MediaScannerConnection",
        )
        assertWithMessage("Only :actions may change a file").that(hits(writing) { it.startsWith("actions/") }).isEmpty()
    }

    @Test
    fun onlyTheAppShellLogsAndNeverAFileName() {
        val logging = listOf("android.util.Log", "println(", "Timber")
        assertWithMessage("Modules that read files must not log").that(hits(logging) { it.startsWith("app/") }).isEmpty()
    }

    private companion object {
        const val PURGER = "actions/src/main/kotlin/app/tidyfox/actions/TrashPurger.kt"
    }
}
