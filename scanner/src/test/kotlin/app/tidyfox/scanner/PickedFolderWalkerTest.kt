package app.tidyfox.scanner

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class PickedFolderWalkerTest {

    private val folder = PickedFolder("content://docs/tree/primary%3ANotes", "root", "Notes")

    @Test
    fun walksSubfoldersAndSkipsHiddenEntries() {
        val tree = MapDocumentTree(
            mapOf(
                "root" to listOf(
                    TreeNode("a", "a.pdf", isDirectory = false, sizeBytes = 10, lastModifiedMillis = 1_700_000_000_999),
                    TreeNode("sem1", "Sem 1", isDirectory = true, sizeBytes = 0, lastModifiedMillis = 0),
                    TreeNode("h", ".hidden", isDirectory = true, sizeBytes = 0, lastModifiedMillis = 0),
                ),
                "sem1" to listOf(TreeNode("b", "b.pptx", isDirectory = false, sizeBytes = 20, lastModifiedMillis = 0)),
                "h" to listOf(TreeNode("c", "c.pdf", isDirectory = false, sizeBytes = 30, lastModifiedMillis = 0)),
            ),
        )

        val found = PickedFolderWalker(tree).walk(folder).associateBy { it.name }

        assertThat(found.keys).containsExactly("a.pdf", "b.pptx")
        assertThat(found.getValue("b.pptx").folder).isEqualTo("Notes/Sem 1")
        assertThat(found.getValue("a.pdf").path).isEqualTo("content://docs/tree/primary%3ANotes/document/a")
        assertThat(found.getValue("a.pdf").dateModified).isEqualTo(Instant.ofEpochSecond(1_700_000_000))
    }
}
