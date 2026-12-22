package app.tidyfox.analyzers.preview

import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class TitlePickerTest {

    @Test
    fun trustOrderDecidesNotTheOrderFound() {
        val candidates = listOf(
            TitleCandidate("Unit 3 Normalization", TitleSource.LARGEST_TEXT),
            TitleCandidate("DBMS Normalization Notes", TitleSource.METADATA),
        )

        assertThat(TitlePicker.pick(candidates, "x.pdf")).isEqualTo(TitleCandidate("DBMS Normalization Notes", TitleSource.METADATA))
    }

    @Test
    fun boilerplateIsSkippedForTheNextCandidate() {
        val candidates = listOf(
            TitleCandidate("Department of Computer Science", TitleSource.LARGEST_TEXT),
            TitleCandidate("Process Scheduling", TitleSource.FIRST_SLIDE),
        )
        val boilerplate = setOf(TitlePicker.key("DEPARTMENT OF COMPUTER SCIENCE"))

        assertThat(TitlePicker.pick(candidates, "os.pptx", boilerplate).text).isEqualTo("Process Scheduling")
    }

    @Test
    fun unknownCharacterBoxesAreTidiedAndAnonymousIsNoTitle() {
        val candidates = listOf(
            TitleCandidate("(anonymous)", TitleSource.METADATA),
            TitleCandidate("Module 4 \uFFFD Tutorial Sheet", TitleSource.LARGEST_TEXT),
        )

        assertThat(TitlePicker.pick(candidates, "x.pdf")).isEqualTo(TitleCandidate("Module 4 – Tutorial Sheet", TitleSource.LARGEST_TEXT))
        assertThat(TitlePicker.tidy("Experi\uFFFDment")).isEqualTo("Experiment")
    }

    @Test
    fun codeSentencesAndScrapsFromThePageAreNoTitle() {
        val strays = listOf(
            "> print (atb)", "loop2:", "if (x > 3) { stop() }", "• Write only your number in the box",
            "other academic purpose.", "programming method would you choose, and why? (3 Marks)",
            "Note: Students may contact the office for more details.",
            "Two factories recorded their daily output for ten days. Determine which",
            "M)Zu, us o", "0 td .Sr J", "Wednesday", "THANK YOU",
        )
        for (stray in strays) {
            val picked = TitlePicker.pick(listOf(TitleCandidate(stray, TitleSource.LARGEST_TEXT)), "Lab notes.pdf")
            assertThat(picked).isEqualTo(TitleCandidate("Lab notes", TitleSource.FILE_NAME))
        }
    }

    @Test
    fun unusualButRealTitlesFromThePageAreKept() {
        val real = listOf(
            "malloc() method", "E-R Model", "Exp 11", "CAT 1", "MATLAB Code:", "Module 6: Software Evolution",
            "Sample Executive Summary: Sunco I.M. Student The University of Arizona", "മഴ", "数学",
            "Experiment-3 Applying linear regression to real data; interpreting the coefficients",
        )
        for (title in real) {
            assertThat(TitlePicker.pick(listOf(TitleCandidate(title, TitleSource.LARGEST_TEXT)), "x.pdf").text).isEqualTo(title)
        }
    }

    @Test
    fun aTitlePropertyIsNotHeldToThePageRules() {
        val property = TitleCandidate("iOS", TitleSource.METADATA)

        assertThat(TitlePicker.pick(listOf(property), "x.pdf")).isEqualTo(property)
    }

    @Test
    fun defaultTitlesFromSlideToolsAreNoTitle() {
        for (default in listOf("Photo Album", "PptxGenJS Presentation")) {
            val candidates = listOf(
                TitleCandidate(default, TitleSource.METADATA),
                TitleCandidate("Fundamentals of Graphs", TitleSource.LARGEST_TEXT),
            )

            assertThat(TitlePicker.pick(candidates, "x.pdf").text).isEqualTo("Fundamentals of Graphs")
        }
    }

    @Test
    fun withNothingUsableTheCleanedFileNameIsTheTitle() {
        assertThat(TitlePicker.pick(emptyList(), "DBMS_unit_3_notes (1).pdf"))
            .isEqualTo(TitleCandidate("DBMS unit 3 notes", TitleSource.FILE_NAME))
    }

    @Test
    fun cleansCommonFileNameNoise() {
        assertThat(TitlePicker.cleanFileName("OS Lab Manual - Copy.docx")).isEqualTo("OS Lab Manual")
        assertThat(TitlePicker.cleanFileName("Maths%20Assignment[2].pdf")).isEqualTo("Maths Assignment")
        assertThat(TitlePicker.cleanFileName("v1.2 release notes.md")).isEqualTo("v1.2 release notes")
        assertThat(TitlePicker.cleanFileName("(1).pdf")).isEqualTo("(1).pdf")
    }

    @Test
    fun boilerplateNeedsThreeDifferentFilesAndIgnoresCopies() {
        val header = TitleCandidate("Tidyfox Institute of Technology", TitleSource.LARGEST_TEXT)
        val shared = TitlePicker.boilerplate(
            listOf(
                TitlePicker.Labelled("a", listOf(header)),
                TitlePicker.Labelled("b", listOf(header)),
                TitlePicker.Labelled("c", listOf(header)),
            ),
        )
        val copies = TitlePicker.boilerplate(
            listOf(
                TitlePicker.Labelled("same", listOf(header)),
                TitlePicker.Labelled("same", listOf(header)),
                TitlePicker.Labelled("other", listOf(header)),
            ),
        )

        assertThat(shared).containsExactly(TitlePicker.key(header.text))
        assertThat(copies).isEmpty()
    }

    private val hrm = "human resource management"
    private val micro = "bece204l microprocessors and microcontrollers"
    private val college = "vellore institute of technology chennai"

    @Test
    fun aGenericTitleGetsTheSubjectFromTheSharedCourseHeader() {
        val candidates = listOf(
            TitleCandidate("Human Resource Management", TitleSource.METADATA),
            TitleCandidate("Module 3", TitleSource.FIRST_SLIDE),
        )

        assertThat(TitlePicker.pick(candidates, "Module 3.pptx", setOf(hrm)))
            .isEqualTo(TitleCandidate("Module 3 · Human Resource Management", TitleSource.FIRST_SLIDE))
    }

    @Test
    fun theCourseCodeIsDroppedAndCollegeNamesAreNeverASubject() {
        val candidates = listOf(
            TitleCandidate("VELLORE INSTITUTE OF TECHNOLOGY CHENNAI", TitleSource.METADATA),
            TitleCandidate("BECE204L - Microprocessors and Microcontrollers", TitleSource.LARGEST_TEXT),
        )

        assertThat(TitlePicker.pick(candidates, "6.Module 4 12.8.25.pdf", setOf(college, micro)).text)
            .isEqualTo("6.Module 4 12.8.25 · Microprocessors and Microcontrollers")
    }

    @Test
    fun aGenericTitleWithNoSharedHeaderStaysAsItIs() {
        val candidates = listOf(TitleCandidate("Digital Assignment 1", TitleSource.LARGEST_TEXT))

        assertThat(TitlePicker.pick(candidates, "DA1.pdf", setOf(college)).text).isEqualTo("Digital Assignment 1")
    }

    @Test
    fun aRealTitleGetsNoSubject() {
        val candidates = listOf(
            TitleCandidate("Human Resource Management", TitleSource.METADATA),
            TitleCandidate("Evolution and Development of HRM", TitleSource.FIRST_SLIDE),
        )

        assertThat(TitlePicker.pick(candidates, "Module 1.pptx", setOf(hrm)).text).isEqualTo("Evolution and Development of HRM")
    }

    @Test
    fun genericTitlesAreSpottedAndRealOnesAreNot() {
        listOf("Module 3", "DA-3", "Digital Assignment – 3", "6.Module 4 12.8.25", "CAT 1 QP", "Experiment 7", "Module 1 - Tutorial sheet 2", "Lab ex6", "Unit IV", "Reference books")
            .forEach { assertWithMessage(it).that(TitlePicker.isGeneric(it)).isTrue() }
        listOf("Human Resource Management", "Course Registration- Winter Semester 24-25", "Introduction to Python", "8085 Microprocessor", "3 2026")
            .forEach { assertWithMessage(it).that(TitlePicker.isGeneric(it)).isFalse() }
    }

    @Test
    fun aTitlePropertyThatIsJustAFileNameIsSkipped() {
        val candidates = listOf(
            TitleCandidate("Experiment-7.R", TitleSource.METADATA),
            TitleCandidate("Testing of hypothesis for one sample mean", TitleSource.LARGEST_TEXT),
        )

        assertThat(TitlePicker.pick(candidates, "x.pdf").text).isEqualTo("Testing of hypothesis for one sample mean")
    }

    @Test
    fun aSubjectTheTextNeverMentionsIsNotUsed() {
        val stale = "seminar on fpga based flexible autopilot platform for unmanned systems"
        val candidates = listOf(TitleCandidate("Seminar on FPGA Based Flexible Autopilot Platform for Unmanned Systems", TitleSource.METADATA))
        val text = "Module 4: 8051 timers and interrupts"

        val title = TitlePicker.pick(candidates, "MODULE-4.pptx", setOf(stale)) { TitlePicker.mentions(text, it) }

        assertThat(title.text).isEqualTo("MODULE-4")
    }

    @Test
    fun aCollegeNameIsNeverATitle() {
        val candidates = listOf(
            TitleCandidate("VELLORE INSTITUTE OF TECHNOLOGY CHENNAI", TitleSource.LARGEST_TEXT),
            TitleCandidate("Interaction Diagram", TitleSource.HEADING),
        )

        assertThat(TitlePicker.pick(candidates, "Ex6.pdf").text).isEqualTo("Interaction Diagram")
        assertThat(TitlePicker.mentions("Unit 2 - Human Resource Management, basics", "human resource MANAGEMENT")).isTrue()
        assertThat(TitlePicker.mentions("resource management", "Human Resource Management")).isFalse()
    }

    @Test
    fun aMeaninglessFileNameGivesWayToTheSharedSubject() {
        val candidates = listOf(TitleCandidate("Human Resource Management", TitleSource.LARGEST_TEXT))

        assertThat(TitlePicker.pick(candidates, "DOC-20261127-WA0003.pdf", setOf(hrm)))
            .isEqualTo(TitleCandidate("Human Resource Management", TitleSource.LARGEST_TEXT))
        // A real file name still wins over a shared header.
        assertThat(TitlePicker.pick(candidates, "HRM notes unit 2.pdf", setOf(hrm)).text).isEqualTo("HRM notes unit 2")
    }

    @Test
    fun meaninglessNamesAreSpotted() {
        listOf("DOC-20261127-WA0003", "255086 c634c75ccb934eb6b5dd1d039439b983", "IMG 20250101 WA0001", "12.8.25", "scan 001")
            .forEach { assertWithMessage(it).that(TitlePicker.isMeaningless(it)).isTrue() }
        listOf("Module 7", "standing waves derivation", "DBMS u2", "Final list1")
            .forEach { assertWithMessage(it).that(TitlePicker.isMeaningless(it)).isFalse() }
    }
}
