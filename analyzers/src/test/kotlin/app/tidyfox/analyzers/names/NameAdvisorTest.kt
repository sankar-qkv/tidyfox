package app.tidyfox.analyzers.names

import app.tidyfox.core.model.text.TitleSource
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class NameAdvisorTest {

    @Test
    fun machineMadeNamesAreUnclear() {
        listOf(
            "DOC-20261127-WA0006.pdf", "DOC-20261127-WA0006..pdf", "DOC-20241121-WA0003 (2).docx", "IMG-20260101-WA0011.pdf",
            "9876543210.pdf", "2026-11-27.pdf", "12.8.25.pptx", "download (3).pdf", "document.pdf", "Untitled.docx",
            "Untitled document.docx", "New Document(4) 12-Nov-2026 10-32-11.pdf", "CamScanner 11-20-2026 14.05.pdf",
            "Adobe Scan 12 Nov 2026.pdf", "WhatsApp Image 2026-11-27 at 10.32.11 AM.pdf", "Scanned_20261127-1032.pdf",
            "3f2b8a90-1c4d-4e5f-8a7b-9c0d1e2f3a4b.pdf", "d41d8cd98f00b204e9800998ecf8427e.pdf", "x8Kj2LmQ9.pdf", "xkqzvbn.pdf",
        ).forEach { assertWithMessage(it).that(NameAdvisor.isUnclear(it)).isTrue() }
    }

    @Test
    fun aNameWithOneRealWordOrLabelIsLeftAlone() {
        listOf(
            "DBMS_unit_3_notes.pdf", "OS.pdf", "DA-3.pdf", "BCSE302L.pdf", "unit4.pptx", "Marksheet 2026.pdf",
            "DOC-20261127 lab report.pdf", "Resume.pdf", "facade.pdf", "Exam 24.pdf", "இயற்பியல்.pdf", "नोट्स 3.pdf",
            "CamScanner physics.pdf", "Module 3.pdf", "MachineLearning.pdf",
            "21ABC0000 DA-1.docx", "Da3_21abc0000.pdf", "ts5reading.pdf",
        ).forEach { assertWithMessage(it).that(NameAdvisor.isUnclear(it)).isFalse() }
    }

    private fun suggest(title: String?, source: TitleSource? = TitleSource.LARGEST_TEXT, name: String = "DOC-20261127-WA0006.pdf") =
        NameAdvisor.suggest(name, title, source)

    @Test
    fun suggestsTheTitleFoundInsideTheFile() {
        assertThat(suggest("Human Resource Management")).isEqualTo("Human Resource Management.pdf")
        assertThat(suggest("Module 3 · Human Resource Management")).isEqualTo("Module 3 - Human Resource Management.pdf")
        assertThat(suggest("Input/Output: \"why?\"")).isEqualTo("Input Output why.pdf")
        assertThat(suggest("1234567890 20001 Example Exp", name = "1234567890.pdf")).isEqualTo("20001 Example Exp.pdf")
    }

    @Test
    fun noSuggestionWithoutABetterTitle() {
        assertThat(suggest(null, null)).isNull()
        assertThat(suggest("DOC 20261127 WA0006", TitleSource.FILE_NAME)).isNull()
        assertThat(suggest("Module 3")).isNull()
        assertThat(suggest("12 Nov 2026")).isNull()
        assertThat(suggest("Human Resource Management", name = "HRM notes.pdf")).isNull()
    }

    @Test
    fun longTitlesAreCutAtAWordAndNeverTooLongForStorage() {
        val long = checkNotNull(NameAdvisor.asFileName("Forensic sciences and their significance in modern criminology and evidence law in India"))
        assertThat(long).isEqualTo("Forensic sciences and their significance in modern criminology and evidence law")

        val tamil = checkNotNull(NameAdvisor.asFileName("இயற்பியல் ".repeat(20)))
        assertThat(tamil.toByteArray().size).isAtMost(200)
        assertThat(NameAdvisor.asFileName(" ../:* ")).isNull()
    }

    @Test
    fun aTakenNameGetsANumber() {
        val taken = setOf("OS.pdf", "OS (2).pdf")
        assertThat(NameAdvisor.freeName("OS.pdf") { it in taken }).isEqualTo("OS (3).pdf")
        assertThat(NameAdvisor.freeName("CN.pdf") { it in taken }).isEqualTo("CN.pdf")
    }
}
