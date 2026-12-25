package app.tidyfox.core.db

import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.IndexedDoc
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * What the library is grouped into: subjects, sets of copies and sets of
 * similar files, plus one vector per file for "more like this". Groups only
 * describe files; saving one never touches a file.
 */
interface GroupIndex {

    /** Changes whenever a document, its text or its vectors changed, so groups are only made again when needed. */
    suspend fun libraryStamp(): String

    /** Every live document (PDF, slides, Word, notes), with what grouping needs to know about it. */
    suspend fun inputs(): List<GroupInput>

    /** Live documents that have the size of another live file and no content hash yet. */
    suspend fun unhashedSizeTwins(): List<FileItem>

    /** Stores [file]'s hash, unless the file changed since it was listed. */
    suspend fun saveContentHash(file: FileItem, sha256: String)

    /** The subjects as last saved: which live files are in each, and whether the user named it. */
    suspend fun savedSubjects(): List<SavedSubject>

    /** Replaces every group and vector. A name the user gave is never changed or lost. */
    suspend fun save(subjects: List<NewSubject>, copies: List<NewCopySet>, similar: List<List<Long>>, vectors: Map<Long, FloatArray>)

    /** A null or blank [name] goes back to the automatic one. */
    suspend fun rename(subjectId: Long, name: String?)

    /** Every subject with live files, largest first. */
    fun observeSubjects(): Flow<List<Subject>>

    /** One subject with its files, newest first; null when it is gone. */
    fun observeSubject(id: Long): Flow<SubjectFiles?>

    fun observeCopySets(): Flow<List<CopySetFiles>>

    fun observeSimilarSets(): Flow<List<List<IndexedDoc>>>

    /** Live files' vectors, by file id. Two files are as alike as the dot product of theirs. */
    suspend fun vectors(): Map<Long, FloatArray>
}

data class GroupInput(
    val fileId: Long,
    val name: String,
    val title: String?,
    val folder: String,
    val modified: Instant,
    val isFavorite: Boolean,
    val contentHash: String?,
    /** Zero for files without text. */
    val pageCount: Int,
    val hasText: Boolean,
)

/** [autoName] is the name made from its key words, which a user's own name hides. */
data class SavedSubject(val id: Long, val autoName: String, val isNamedByUser: Boolean, val fileIds: Set<Long>)

/** [id] continues a saved subject; null makes a new one. */
data class NewSubject(val id: Long?, val name: String, val fileIds: List<Long>)

enum class CopyMatch { SAME_FILE, SAME_TEXT, PART_OF_KEPT }

data class NewCopy(val fileId: Long, val match: CopyMatch, val extraWords: Int)

data class NewCopySet(val keepId: Long, val copies: List<NewCopy>)

data class Subject(
    val id: Long,
    val name: String,
    val isNamedByUser: Boolean,
    val fileCount: Int,
    val totalBytes: Long,
    val oldest: Instant,
    val newest: Instant,
)

data class SubjectFiles(val subject: Subject, val files: List<IndexedDoc>)

/** [extraWords]: how many words the kept file has beyond this one. */
data class CopyFile(val doc: IndexedDoc, val match: CopyMatch, val extraWords: Int)

/** [keep] holds everything the [copies] do. */
data class CopySetFiles(val keep: IndexedDoc, val copies: List<CopyFile>)
