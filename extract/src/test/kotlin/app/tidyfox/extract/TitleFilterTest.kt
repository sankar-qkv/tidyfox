package app.tidyfox.extract

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TitleFilterTest {

    @Test
    fun rejectsTitlesToolsWriteByDefault() {
        listOf(
            null, "", "  ", "ab", "123", "Microsoft Word - Document1", "Microsoft PowerPoint - unit2.pptx",
            "PowerPoint Presentation", "Document1", "Presentation 3", "notes_final.pdf", "Untitled document", "Slide 1",
        ).forEach { assertThat(TitleFilter.accept(it)).isNull() }
    }

    @Test
    fun keepsRealTitlesTidied() {
        assertThat(TitleFilter.accept("  Database   Normalization\nNotes ")).isEqualTo("Database Normalization Notes")
        assertThat(TitleFilter.accept("DBMS")).isEqualTo("DBMS")
    }
}
