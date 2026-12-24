package app.tidyfox.extract

import app.tidyfox.analyzers.preview.KeyPhrases
import app.tidyfox.analyzers.preview.TitlePicker
import app.tidyfox.core.db.DocLabel
import app.tidyfox.core.db.LabelInput
import app.tidyfox.core.db.TextIndex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Gives every file with text its preview-card title and key phrases. Both
 * need the whole library: a title many different files share is
 * boilerplate, and a phrase is "key" only if few other files use it. So the
 * job relabels every file whenever a new one was read. It reads stored text
 * only; files on disk are not touched.
 */
class DocumentLabeler internal constructor(
    private val textIndex: TextIndex,
    private val ioDispatcher: CoroutineDispatcher,
    private val rulesVersion: RulesVersion,
) {

    /** Which [TitlePicker.VERSION] made the stored labels; kept outside the database. */
    interface RulesVersion {
        fun get(): Int

        fun set(version: Int)
    }

    /**
     * Labels the library if some file is not labelled yet; if only the title
     * rules are newer, picks the titles again. Returns how many files were
     * labelled in full or given a title by newer rules.
     */
    suspend fun labelIfNeeded(shouldStop: () -> Boolean = { false }): Int = when {
        textIndex.needsLabels() -> labelAll(shouldStop)
        rulesVersion.get() < TitlePicker.VERSION -> withContext(ioDispatcher) { saveTitles(textIndex.labelInputs(), shouldStop)?.size ?: 0 }
        else -> 0
    }

    /** Only the titles, which take seconds where key phrases for a large library take minutes. */
    suspend fun titleIfNeeded(shouldStop: () -> Boolean = { false }) {
        if (textIndex.needsLabels()) withContext(ioDispatcher) { saveTitles(textIndex.labelInputs(), shouldStop) }
    }

    /**
     * Titles are quick and saved first, so a job Android stops while it works
     * on the key phrases still leaves good titles. Returns 0 if [shouldStop]
     * says so midway; the key phrases then wait for the next run.
     */
    suspend fun labelAll(shouldStop: () -> Boolean = { false }): Int = withContext(ioDispatcher) {
        val files = textIndex.labelInputs()
        if (files.isEmpty()) return@withContext 0
        val titles = saveTitles(files, shouldStop) ?: return@withContext 0

        // Pass 1: each file's own best phrases.
        val top = HashMap<Long, List<KeyPhrases.Phrase>>(files.size * 2)
        for (file in files) {
            if (shouldStop()) return@withContext 0
            top[file.fileId] = KeyPhrases.count(text(file)).top()
        }
        // Pass 2: how many files use each of those phrases.
        val df = KeyPhrases.DocumentFrequency(top.values.flatMapTo(HashSet()) { phrases -> phrases.map { it.key } })
        for (file in files) {
            if (shouldStop()) return@withContext 0
            df.add(KeyPhrases.count(text(file)))
        }
        textIndex.saveLabels(titles.map { it.copy(keyPhrases = KeyPhrases.pick(top.getValue(it.fileId), df)) })
        titles.size
    }

    /** Picks and stores every title. Only files that share a header need their text read. Null if stopped. */
    private suspend fun saveTitles(files: List<LabelInput>, shouldStop: () -> Boolean): List<DocLabel>? {
        val boilerplate = TitlePicker.boilerplate(files.map { TitlePicker.Labelled(contentKey(it), it.candidates) })
        val titles = files.map { file ->
            if (shouldStop()) return null
            val subjects = TitlePicker.possibleSubjects(file.candidates, boilerplate)
            val inText = if (subjects.isEmpty()) emptySet() else text(file).let { text -> subjects.filterTo(HashSet()) { TitlePicker.mentions(text, it) } }
            val title = TitlePicker.pick(file.candidates, file.name, boilerplate) { it in inText }
            DocLabel(file.fileId, title.text, title.source, keyPhrases = null)
        }
        textIndex.saveLabels(titles)
        rulesVersion.set(TitlePicker.VERSION)
        return titles
    }

    private suspend fun text(file: LabelInput): String = textIndex.chunks(file.fileId).joinToString("\n") { it.text }

    /** Copies of one document have the same page and character counts. */
    private fun contentKey(file: LabelInput) = "${file.pageCount}:${file.charCount}"
}
