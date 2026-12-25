package app.tidyfox.index

import app.tidyfox.analyzers.command.Command
import app.tidyfox.analyzers.command.CommandPlace
import app.tidyfox.analyzers.command.CommandType
import app.tidyfox.analyzers.command.DateSpan
import app.tidyfox.analyzers.command.TopicWords
import app.tidyfox.analyzers.group.dot
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.Subject
import app.tidyfox.core.model.file.DownloadFolders
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.IndexedDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.ZoneId
import kotlin.math.sqrt

/** Why a file is in the answer to a command. */
sealed interface WhyFound {
    /** Its type, dates, size or place are what was asked for. */
    data object Filters : WhyFound

    /** Its name or title has the words of the topic. */
    data object Name : WhyFound

    data class InSubject(val subject: Subject) : WhyFound

    /** A passage on [page] has the words of the topic. */
    data class InText(val page: Int) : WhyFound

    /** Search ranks it close to the topic, though it does not have all the words. */
    data object Similar : WhyFound
}

data class FoundFile(val item: IndexedDoc, val why: WhyFound) {
    val file: FileItem get() = item.file
}

data class CommandMatches(
    /** What the command is about. */
    val files: List<FoundFile> = emptyList(),
    /**
     * Less certain ones. For a change: files that mention the topic without
     * being named after it, left out unless the user adds them. For a search:
     * files that are only similar.
     */
    val maybe: List<FoundFile> = emptyList(),
    /** Subjects named after the topic, largest first. */
    val subjects: List<Subject> = emptyList(),
    /** When copies were asked for: sets of which one file must stay. */
    val keepSets: List<Set<Long>> = emptyList(),
    /** Favorites a change leaves alone. */
    val favoritesLeftOut: Int = 0,
)

/** Looks up which files a command describes. Reads the database only. */
interface CommandFinder {
    /** [dates] joins the command's own dates and those of its semester. */
    suspend fun find(command: Command, dates: DateSpan?): CommandMatches

    /** Frees what searching loaded. */
    suspend fun close()
}

internal class LibraryCommandFinder(
    private val files: FileIndex,
    private val documents: Flow<List<IndexedDoc>>,
    private val groups: GroupIndex,
    private val search: DocumentSearch,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : CommandFinder {

    override suspend fun find(command: Command, dates: DateSpan?): CommandMatches = withContext(Dispatchers.Default) {
        val titled = documents.first().associateBy { it.file.id }
        val copySets = if (command.copiesOnly) groups.observeCopySets().first() else emptyList()
        val spare = copySets.flatMapTo(HashSet()) { set -> set.copies.map { it.doc.file.id } }
        val filter = Filter(command, dates, zone())
        val fitting = files.observeLive().first().filter { filter.fits(it) && (!command.copiesOnly || it.id in spare) }
        // Picked folders are read-only, and a favorite changes only when the user picks it.
        val (favorites, candidates) = when {
            command.action.changesFiles -> fitting.filterNot { it.isPickedFolderFile }.partition { it.isFavorite }
            else -> emptyList<FileItem>() to fitting
        }
        val byId = candidates.associate { it.id to (titled[it.id] ?: IndexedDoc(it, null)) }
        val order = if (command.largestFirst) compareByDescending<FoundFile> { it.file.sizeBytes } else compareByDescending { it.file.dateModified }
        val keepSets = copySets.map { set -> (set.copies.map { it.doc } + set.keep).mapTo(HashSet()) { it.file.id } }

        val topic = command.topic
        if (topic == null) {
            val found = byId.values.map { FoundFile(it, WhyFound.Filters) }.sortedWith(order)
            return@withContext CommandMatches(found, keepSets = keepSets, favoritesLeftOut = favorites.size)
        }

        val named = ArrayList<Subject>()
        val found = LinkedHashMap<Long, FoundFile>()
        val whole = listOfNotNull(TopicWords.of(topic))
        var meant = whole
        for (words in listOf(whole, TopicWords.parts(topic))) {
            if (found.isNotEmpty()) break
            meant = (whole + words).distinct()
            groups.observeSubjects().first().filter { subject -> words.any { it.fits(subject.name) } }.forEach { subject ->
                val members = groups.observeSubject(subject.id).first()?.files.orEmpty().mapNotNull { byId[it.file.id] }
                if (members.isNotEmpty()) named += subject
                members.forEach { found.putIfAbsent(it.file.id, FoundFile(it, WhyFound.InSubject(subject))) }
            }
            // A file's own name says more than its subject's.
            byId.values.filter { item -> words.any { it.fits("${item.file.name} ${item.doc?.title.orEmpty()}") } }
                .forEach { found[it.file.id] = FoundFile(it, WhyFound.Name) }
        }
        val mentions = search.mentions(meant) { it.id in byId }.map { (id, page) -> FoundFile(byId.getValue(id), WhyFound.InText(page)) }.associateBy { it.file.id }
        if (command.action.changesFiles) {
            CommandMatches(
                files = found.values.sortedWith(order),
                maybe = mentions.values.filter { it.file.id !in found }.sortedWith(order),
                subjects = named,
                keepSets = keepSets,
                favoritesLeftOut = favorites.count { file -> whole.any { it.fits("${file.name} ${titled[file.id]?.doc?.title.orEmpty()}") } },
            )
        } else {
            // A mention opens at its page, so it says more than a name does.
            val all = found + mentions
            val ranked = search.search(topic) { it.id in byId }.map { it.item }
            val place = ranked.withIndex().associate { (i, item) -> item.file.id to i }
            val best = if (command.largestFirst) order else compareBy<FoundFile> { place[it.file.id] ?: place.size }.then(order)
            val similar = alikeOnly(ranked.filter { it.file.id !in all }, all.keys).map { FoundFile(it, WhyFound.Similar) }
            CommandMatches(all.values.sortedWith(best), if (command.largestFirst) similar.sortedWith(order) else similar, named)
        }
    }

    /**
     * Search always fills its list, however weak the last ones are. Of those,
     * keeps the few that are close in meaning to the files that were found.
     */
    private suspend fun alikeOnly(ranked: List<IndexedDoc>, found: Set<Long>): List<IndexedDoc> {
        val vectors = if (found.isEmpty()) emptyMap() else groups.vectors()
        val foundVectors = found.mapNotNull(vectors::get)
        if (foundVectors.isEmpty()) return ranked.take(MAX_SIMILAR)
        val centre = FloatArray(foundVectors.first().size) { i -> foundVectors.sumOf { it[i].toDouble() }.toFloat() }
        val least = MIN_SIMILARITY * sqrt(dot(centre, centre))
        return ranked.filter { item -> vectors[item.file.id]?.let { dot(it, centre) >= least } == true }.take(MAX_SIMILAR)
    }

    override suspend fun close() = search.close()

    /** Everything in a command but its topic. */
    private class Filter(private val command: Command, private val dates: DateSpan?, private val zone: ZoneId) {
        /** A file asked for by its own name can be of any type. */
        private val extensions: Set<String>? = when {
            command.types.isNotEmpty() -> command.types.flatMapTo(HashSet()) { it.extensions }
            command.topic?.let(FILE_NAME::containsMatchIn) == true -> null
            else -> CommandType.DOCUMENTS.flatMapTo(HashSet()) { it.extensions }
        }

        fun fits(file: FileItem): Boolean =
            (extensions == null || file.ext.lowercase() in extensions) &&
                (dates == null || file.dateModified.atZone(zone).toLocalDate() in dates) &&
                (command.minBytes?.let { file.sizeBytes >= it } ?: true) &&
                (command.maxBytes?.let { file.sizeBytes <= it } ?: true) &&
                isIn(command.place, file.folder)

        private fun isIn(place: CommandPlace?, folder: String): Boolean = when (place) {
            null -> true
            CommandPlace.WhatsApp -> folder.contains("whatsapp", ignoreCase = true)
            CommandPlace.Telegram -> folder.contains("telegram", ignoreCase = true)
            CommandPlace.Downloads -> DownloadFolders.isDownloads(folder)
            is CommandPlace.Folder -> "/${folder.trim('/')}/".contains("/${place.name.trim('/')}/", ignoreCase = true)
        }
    }

    private companion object {
        const val MAX_SIMILAR = 10

        /** How close to the middle of the found files; zero is as alike as any two files in the library. */
        const val MIN_SIMILARITY = 0.4f
        val FILE_NAME = Regex("""\S\.[A-Za-z0-9]{2,5}(?:\s|$)""")
    }
}
