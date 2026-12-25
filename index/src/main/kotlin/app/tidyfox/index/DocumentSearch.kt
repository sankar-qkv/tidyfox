package app.tidyfox.index

import app.tidyfox.analyzers.command.TopicWords
import app.tidyfox.core.db.KeywordMatch
import app.tidyfox.core.db.SearchChunk
import app.tidyfox.core.db.SearchIndex
import app.tidyfox.core.db.VectorProgress
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.IndexedDoc
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One file that answers a search, with the page that answers it best. */
data class SearchResult(
    val item: IndexedDoc,
    /** Null when only the file's name or title matched. */
    val page: Int?,
    /** A few lines around the match. */
    val snippet: String,
    /** The searched words inside [snippet]. */
    val highlights: List<IntRange>,
    /** Other files with the same content, folded into this result. */
    val copies: Int,
)

/**
 * Finds documents three ways at once (words in the text, meaning of the
 * text, words in the name or title) and merges the three rankings. Works on
 * the database alone: no file is opened, and nothing leaves the phone.
 */
class DocumentSearch internal constructor(
    private val index: SearchIndex,
    private val documents: Flow<List<IndexedDoc>>,
    private val embedder: Embedder,
    private val dispatcher: CoroutineDispatcher,
) {
    private val lock = Mutex()
    private var table: VectorTable? = null

    /** How much of the library can be found by meaning; the rest is found by word and name. */
    val meaningProgress: Flow<VectorProgress> get() = index.observeVectorProgress()

    /** Files [accept] turns down take no place in the results. */
    suspend fun search(input: String, accept: (FileItem) -> Boolean = { true }): List<SearchResult> = withContext(dispatcher) {
        lock.withLock {
            val query = Query.parse(input) ?: return@withLock emptyList()
            val docs = documents.first().filter { accept(it.file) }.associateBy { it.file.id }

            val bestByWord = LinkedHashMap<Long, Long>()
            index.keywordMatches(query.fullText)
                .map { it to Ranking.bm25(it.matchInfo) }
                .sortedByDescending { it.second }
                .forEach { (match, _) -> bestByWord.putIfAbsent(match.fileId, match.chunkId) }
            val bestByMeaning = closestInMeaning(query).filter { it.fileId in docs }.take(MEANING_FILES).associate { it.fileId to it.chunkId }
            val byName = Ranking.byName(query, docs.mapValues { (_, doc) -> "${doc.file.name.substringBeforeLast('.')} ${doc.doc?.title.orEmpty()}" })

            // Copies share a place, or five copies of one file would push everything else down the lists.
            val original = HashMap<String, Long>()
            fun unique(files: Collection<Long>) = files.mapNotNull { id -> docs[id]?.let { original.getOrPut(contentKey(it)) { id } } }.distinct()
            val ranked = Ranking.fuse(unique(bestByWord.keys), unique(bestByMeaning.keys), unique(byName)).take(MAX_RESULTS)

            val copies = docs.values.groupingBy(::contentKey).eachCount()
            val chunkOf = ranked.associateWith { bestByWord[it] ?: bestByMeaning[it] }
            val chunks = index.chunks(chunkOf.values.filterNotNull()).associateBy { it.id }
            ranked.map { id ->
                val doc = docs.getValue(id)
                result(doc, chunkOf[id]?.let(chunks::get), query, copies.getValue(contentKey(doc)) - 1)
            }
        }
    }

    /**
     * Every file [accept] takes with a passage that has all the words of one of
     * the [topics], and the page of the best such passage. Unlike [search] it
     * has no limit, guesses nothing and lists copies too.
     */
    suspend fun mentions(topics: List<TopicWords>, accept: (FileItem) -> Boolean): Map<Long, Int> = withContext(dispatcher) {
        val accepted = documents.first().filter { accept(it.file) }.mapTo(HashSet()) { it.file.id }
        val best = HashMap<Long, Pair<Long, Double>>()
        for (words in topics.flatMap { it.inText }.distinct()) {
            passagesWith(words).filter { (passage, _) -> passage.fileId in accepted }.forEach { (passage, score) ->
                best.merge(passage.fileId, passage.chunkId to score) { a, b -> if (b.second > a.second) b else a }
            }
        }
        index.chunks(best.values.map { it.first }).associate { it.fileId to it.page }
    }

    /** The passages that have every one of [words], singular or plural, with how well they fit. */
    private suspend fun passagesWith(words: Set<String>): List<Pair<KeywordMatch, Double>> {
        var passages: Map<Long, Pair<KeywordMatch, Double>>? = null
        for (word in words) {
            val hits = index.keywordMatches("\"$word\" OR \"${word}s\"").associate { it.chunkId to (it to Ranking.bm25(it.matchInfo)) }
            passages = passages?.let { sofar ->
                sofar.mapNotNull { (id, passage) -> hits[id]?.let { id to (passage.first to passage.second + it.second) } }.toMap()
            } ?: hits
            if (passages.isEmpty()) break
        }
        return passages.orEmpty().values.toList()
    }

    /** Frees the model and the vectors when the person leaves search. */
    suspend fun close() = withContext(dispatcher) {
        lock.withLock {
            table = null
            embedder.close()
        }
    }

    private suspend fun closestInMeaning(query: Query): List<VectorTable.Hit> {
        val vectors = VectorTable.load(index, table).also { table = it }
        return if (vectors.isEmpty) emptyList() else vectors.closest(embedder.query(query.text))
    }

    private fun result(doc: IndexedDoc, chunk: SearchChunk?, query: Query, copies: Int): SearchResult {
        val snippet = chunk?.let { Snippet.of(it.text, query) }
        return SearchResult(doc, chunk?.page, snippet?.text.orEmpty(), snippet?.highlights.orEmpty(), copies)
    }

    private fun contentKey(item: IndexedDoc): String {
        val doc = item.doc
        return if (doc == null || doc.charCount == 0) "file ${item.file.id}" else "${item.file.ext} ${doc.pageCount} ${doc.charCount}"
    }

    private companion object {
        const val MAX_RESULTS = 50

        /** Meaning gives every file some score; far down the list it is noise. */
        const val MEANING_FILES = 50
    }
}

/** The part of a chunk to show in a result: around the densest group of searched words, or its start. */
internal class Snippet private constructor(val text: String, val highlights: List<IntRange>) {
    companion object {
        fun of(chunk: String, query: Query): Snippet {
            val text = chunk.replace(SPACES, " ").trim()
            val hits = query.findIn(text)
            val from = if (hits.isEmpty()) 0 else hits.maxBy { start -> hits.count { it.first in start.first until start.first + LENGTH } }.first
            // A little context before the first hit, starting at a word.
            val start = if (from <= LEAD) 0 else text.indexOf(' ', from - LEAD).let { if (it in 0 until from) it + 1 else from }
            val end = if (start + LENGTH >= text.length) text.length else text.lastIndexOf(' ', start + LENGTH).let { if (it > from) it else start + LENGTH }
            val before = if (start > 0) "…" else ""
            val shown = before + text.substring(start, end) + if (end < text.length) "…" else ""
            val shift = before.length - start
            return Snippet(shown, hits.filter { it.first >= start && it.last < end }.map { it.first + shift..it.last + shift })
        }

        private val SPACES = Regex("""\s+""")
        private const val LENGTH = 180
        private const val LEAD = 40
    }
}
