package app.tidyfox.index

import app.tidyfox.analyzers.copies.CopyFinder
import app.tidyfox.analyzers.copies.TextFingerprint
import app.tidyfox.analyzers.group.SubjectFinder
import app.tidyfox.analyzers.group.WordProfile
import app.tidyfox.analyzers.wordsOf
import app.tidyfox.core.db.CopyMatch
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.GroupInput
import app.tidyfox.core.db.NewCopy
import app.tidyfox.core.db.NewCopySet
import app.tidyfox.core.db.NewSubject
import app.tidyfox.core.db.SavedSubject
import app.tidyfox.core.db.SearchIndex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Works out which files belong together: subjects, copies and similar files.
 * The result is only a view of the library; no file is moved or changed.
 */
class LibraryGrouper internal constructor(
    private val groups: GroupIndex,
    /** A file's text, chunk by chunk. */
    private val textOf: suspend (Long) -> List<String>,
    private val searchIndex: SearchIndex,
    private val lastStamp: LastStamp,
    private val dispatcher: CoroutineDispatcher,
) {
    /** What the library looked like when it was last grouped; kept outside the database. */
    interface LastStamp {
        fun get(): String?

        fun set(stamp: String)
    }

    private val oneAtATime = Mutex()

    /** Groups the library if a file or the rules changed since last time. Returns true if it did. */
    suspend fun groupIfNeeded(shouldStop: () -> Boolean = { false }): Boolean = oneAtATime.withLock {
        withContext(dispatcher) {
            val stamp = "${SubjectFinder.VERSION}.${CopyFinder.VERSION}/${groups.libraryStamp()}"
            if (stamp == lastStamp.get()) return@withContext false
            group(shouldStop).also { done -> if (done) lastStamp.set(stamp) }
        }
    }

    private class FileText(val fingerprint: TextFingerprint, val words: WordProfile, val chunkCount: Int)

    private suspend fun group(shouldStop: () -> Boolean): Boolean {
        val inputs = groups.inputs()
        val texts = HashMap<Long, FileText>(inputs.size * 2)
        for (input in inputs.filter { it.hasText }) {
            if (shouldStop()) return false
            val chunks = textOf(input.fileId)
            val words = chunks.flatMap(::wordsOf)
            texts[input.fileId] = FileText(TextFingerprint.of(words), WordProfile.of(words, chunks.sumOf(::countTokens), titleWords(input)), chunks.size)
        }
        val vectors = fileVectors(texts)

        val saved = groups.savedSubjects()
        val docs = inputs.mapNotNull { input ->
            val text = texts[input.fileId]?.takeIf { it.fingerprint.wordCount >= CopyFinder.MIN_WORDS } ?: return@mapNotNull null
            val vector = vectors[input.fileId] ?: return@mapNotNull null
            SubjectFinder.Doc(input.fileId, vector, input.modified, text.words, text.fingerprint.key)
        }
        val found = SubjectFinder.find(docs, saved.filter { it.isNamedByUser }.associate { it.id to it.fileIds }, shouldStop) ?: return false
        val copies = findCopies(inputs, texts, shouldStop) ?: return false

        groups.save(continueSaved(found.subjects, saved), copies.copies.map { it.toNew() }, copies.similar, found.vectors)
        return true
    }

    /** One vector per file: the sum of its chunks' vectors. Files still missing some are left for the next run. */
    private suspend fun fileVectors(texts: Map<Long, FileText>): Map<Long, FloatArray> {
        val sums = HashMap<Long, FloatArray>()
        val counts = HashMap<Long, Int>()
        var after = 0L
        while (true) {
            val part = searchIndex.vectors(after, PART)
            if (part.isEmpty()) break
            for (chunk in part) {
                after = chunk.chunkId
                if (chunk.fileId !in texts || chunk.vector.size != Embedding.SIZE) continue
                val sum = sums.getOrPut(chunk.fileId) { FloatArray(Embedding.SIZE) }
                for (i in sum.indices) sum[i] += chunk.vector[i] * chunk.scale
                counts.merge(chunk.fileId, 1, Int::plus)
            }
        }
        return sums.filterKeys { counts[it] == texts.getValue(it).chunkCount }
    }

    private suspend fun findCopies(inputs: List<GroupInput>, texts: Map<Long, FileText>, shouldStop: () -> Boolean): CopyFinder.Result? {
        val docs = inputs.map {
            CopyFinder.Doc(
                it.fileId, it.name, it.modified, it.isFavorite, it.folder.startsWith(APP_FOLDERS, ignoreCase = true),
                it.pageCount, it.contentHash, texts[it.fileId]?.fingerprint,
            )
        }
        return CopyFinder.find(docs, shouldStop) { id -> textOf(id).flatMap(::wordsOf) }
    }

    /**
     * Gives each subject the id of the saved one it shares most files with,
     * so an open screen stays open and a name stays where the user put it.
     */
    private fun continueSaved(subjects: List<SubjectFinder.Subject>, saved: List<SavedSubject>): List<NewSubject> {
        val savedOf = saved.filter { !it.isNamedByUser }.flatMap { subject -> subject.fileIds.map { it to subject.id } }.toMap()
        val ids = HashMap<Int, Long>()
        subjects.forEachIndexed { i, subject -> subject.named?.let { ids[i] = it } }
        val claimed = HashSet<Long>()
        subjects.flatMapIndexed { i, subject ->
            subject.memberIds.mapNotNull(savedOf::get).groupingBy { it }.eachCount().map { (id, shared) -> Triple(i, id, shared) }
        }.sortedByDescending { it.third }.forEach { (i, id, _) -> if (i !in ids && claimed.add(id)) ids[i] = id }
        val named = saved.filter { it.isNamedByUser }
        val filesOf = named.associate { it.id to it.fileIds }
        // A file just edited has no vectors yet, but it still belongs where the user has it.
        val found = subjects.mapIndexed { i, subject ->
            NewSubject(ids[i], subject.name, (subject.memberIds + filesOf[subject.named].orEmpty()).distinct())
        }
        val missing = named.filter { subjects.none { subject -> subject.named == it.id } }
        return found + missing.map { NewSubject(it.id, it.autoName, it.fileIds.toList()) }
    }

    private fun CopyFinder.CopySet.toNew() = NewCopySet(
        keepId,
        copies.map { copy ->
            val match = when (copy.match) {
                CopyFinder.Match.SAME_FILE -> CopyMatch.SAME_FILE
                CopyFinder.Match.SAME_TEXT -> CopyMatch.SAME_TEXT
                CopyFinder.Match.PART_OF_KEPT -> CopyMatch.PART_OF_KEPT
            }
            NewCopy(copy.id, match, copy.extraWords)
        },
    )

    private fun titleWords(input: GroupInput) = wordsOf("${input.title.orEmpty()} ${input.name.substringBeforeLast('.')}")

    private fun countTokens(text: String): Int {
        var tokens = 0
        var inside = false
        for (char in text) {
            val space = char.isWhitespace()
            if (!space && !inside) tokens++
            inside = !space
        }
        return tokens
    }

    private companion object {
        const val APP_FOLDERS = "Android/media"
        const val PART = 2_000
    }
}
