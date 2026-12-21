package app.tidyfox.ui

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Safety rule: labels say only what the data proves. Android records when a
 * file was modified, never when it was opened, so no text in the app may
 * claim to know when a file was opened.
 */
class WordingTest {

    private val resources = File("src/main/res").walkTopDown().filter { it.isFile && it.extension == "xml" && it.parentFile?.name.orEmpty().startsWith("values") }

    @Test
    fun noLabelClaimsToKnowWhenAFileWasOpened() {
        val offending = resources.flatMap { file ->
            file.readLines().filter { Regex("""(?i)\b(opened|last open|not open)""").containsMatchIn(it) }.map { "${file.name}: ${it.trim()}" }
        }.toList()

        assertWithMessage("Say \"not modified since\", never \"not opened since\"").that(offending).isEmpty()
    }

    @Test
    fun theResourcesWereFound() {
        assertWithMessage("expected string resources under src/main/res").that(resources.count()).isAtLeast(2)
    }
}
