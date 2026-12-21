package app.tidyfox.ui.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileIntentsTest {

    private val root = "/storage/emulated/0"

    @Test
    fun foldersOnThePhoneAndOnMemoryCardsGetTheirStorageIds() {
        assertThat(FileIntents.folderDocumentId("$root/Documents/Sem 3/a.pdf", root)).isEqualTo("primary:Documents/Sem 3")
        assertThat(FileIntents.folderDocumentId("$root/a.pdf", root)).isEqualTo("primary:")
        assertThat(FileIntents.folderDocumentId("/storage/1A2B-3C4D/Notes/a.pdf", root)).isEqualTo("1A2B-3C4D:Notes")
        assertThat(FileIntents.folderDocumentId("/storage/1A2B-3C4D/a.pdf", root)).isEqualTo("1A2B-3C4D:")
    }

    @Test
    fun pickedFolderFilesAndOddPathsHaveNoFolderLink() {
        assertThat(FileIntents.folderDocumentId("content://com.android.externalstorage.documents/document/x", root)).isNull()
        assertThat(FileIntents.folderDocumentId("/storage/emulated/10/a.pdf", root)).isNull()
        assertThat(FileIntents.folderDocumentId("/data/a.pdf", root)).isNull()
    }

    @Test
    fun documentTypesOpenWithTheirOwnMimeTypes() {
        assertThat(FileIntents.mimeType("PDF")).isEqualTo("application/pdf")
        assertThat(FileIntents.mimeType("pptx")).isEqualTo("application/vnd.openxmlformats-officedocument.presentationml.presentation")
        assertThat(FileIntents.mimeType("md")).isEqualTo("text/plain")
    }
}
