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
     * Labels the library if some file is not labelled yet, or the labels were
     * made by older rules. Returns how many files were labelled.
     */
    suspend fun labelIfNeeded(shouldStop: () -> Boolean = { false }): Int =
        if (textIndex.needsLabels() || rulesVersion.get() < TitlePicker.VERSION) labelAll(shouldStop) else 0

    /** Returns 0 without saving anything if [shouldStop] says so midway. */
    suspend fun labelAll(shouldStop: () -> Boolean = { false }): Int = withContext(ioDispatcher) {
        val files = textIndex.labelInputs()
        if (files.isEmpty()) return@withContext 0
        val boilerplate = TitlePicker.boilerplate(files.map { TitlePicker.Labelled(contentKey(it), it.candidates) })

        // Pass 1: each file's own best phrases, and which shared headers its text really mentions.
        val top = HashMap<Long, List<KeyPhrases.Phrase>>(files.size * 2)
        val mentioned = HashMap<Long, Set<String>>()
        for (file in files) {
            if (shouldStop()) return@withContext 0
            val text = text(file)
            top[file.fileId] = KeyPhrases.count(text).top()
            val subjects = TitlePicker.possibleSubjects(file.candidates, boilerplate)
            if (subjects.isNotEmpty()) mentioned[file.fileId] = subjects.filterTo(HashSet()) { TitlePicker.mentions(text, it) }
        }
        // Pass 2: how many files use each of those phrases.
        val df = KeyPhrases.DocumentFrequency(top.values.flatMapTo(HashSet()) { phrases -> phrases.map { it.key } })
        for (file in files) {
            if (shouldStop()) return@withContext 0
            df.add(KeyPhrases.count(text(file)))
        }

        val labels = files.map { file ->
            val inText = mentioned[file.fileId].orEmpty()
            val title = TitlePicker.pick(file.candidates, file.name, boilerplate) { it in inText }
            DocLabel(file.fileId, title.text, title.source, KeyPhrases.pick(top.getValue(file.fileId), df))
        }
        textIndex.saveLabels(labels)
        rulesVersion.set(TitlePicker.VERSION)
        labels.size
    }

    private suspend fun text(file: LabelInput): String = textIndex.chunks(file.fileId).joinToString("\n") { it.text }

    /** Copies of one document have the same page and character counts. */
    private fun contentKey(file: LabelInput) = "${file.pageCount}:${file.charCount}"
}
