package app.tidyfox.core.db

import androidx.room.withTransaction
import app.tidyfox.core.db.group.FileGroupEntity
import app.tidyfox.core.db.group.GroupMemberEntity
import app.tidyfox.core.db.group.MemberRow
import app.tidyfox.core.db.group.SubjectRow
import app.tidyfox.core.db.index.DocVecEntity
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.text.IndexedDoc
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant

internal class RoomGroupIndex(private val db: TidyfoxDatabase) : GroupIndex {

    private val dao = db.groupDao()

    /** Photos and other files that are never grouped do not count. */
    override suspend fun libraryStamp(): String = "${inputs().hashCode()}:${dao.textStamp()}"

    override suspend fun inputs(): List<GroupInput> = dao.inputs().filter { isDocument(it.ext) }.map {
        GroupInput(it.id, it.name, it.title, it.folder, Instant.ofEpochMilli(it.dateModified), it.isFavorite, it.contentHash, it.pageCount, it.hasText)
    }

    override suspend fun unhashedSizeTwins(): List<FileItem> = dao.unhashedSizeTwins().filter { isDocument(it.ext) }.map { it.toModel() }

    /** Other types belong to apps and games, whose spare-looking files may matter to them. */
    private fun isDocument(ext: String) = FileKind.of(ext) != FileKind.OTHER

    override suspend fun saveContentHash(file: FileItem, sha256: String) =
        dao.setContentHash(file.id, file.sizeBytes, file.dateModified.toEpochMilli(), sha256)

    override suspend fun savedSubjects(): List<SavedSubject> = dao.savedSubjects().groupBy { it.groupId }.map { (id, members) ->
        SavedSubject(id, members.first().autoLabel, members.first().named, members.mapTo(HashSet()) { it.fileId })
    }

    override suspend fun save(
        subjects: List<NewSubject>,
        copies: List<NewCopySet>,
        similar: List<List<Long>>,
        vectors: Map<Long, FloatArray>,
    ) = db.withTransaction {
        // A file may have been removed while the groups were being worked out.
        val existing = dao.fileIds().toSet()
        dao.clearLiveMembers()
        dao.deleteCopyGroups()
        for (subject in subjects) {
            val continued = subject.id?.takeIf { dao.setAutoLabel(it, subject.name) > 0 }
            val id = continued ?: dao.insertGroup(group(SUBJECT, subject.name))
            dao.insertMembers(subject.fileIds.filter { it in existing }.map { GroupMemberEntity(id, it, 0f, "") })
        }
        dao.deleteEmptyGroups()
        for (set in copies) {
            if (set.keepId !in existing) continue
            val id = dao.insertGroup(group(COPIES, ""))
            dao.insertMembers(listOf(GroupMemberEntity(id, set.keepId, 0f, KEEP)))
            dao.insertMembers(
                set.copies.filter { it.fileId in existing }.map { GroupMemberEntity(id, it.fileId, it.extraWords.toFloat(), it.match.name) },
            )
        }
        for (set in similar) {
            val id = dao.insertGroup(group(SIMILAR, ""))
            dao.insertMembers(set.filter { it in existing }.map { GroupMemberEntity(id, it, 0f, "") })
        }
        dao.clearVectors()
        dao.insertVectors(vectors.filterKeys { it in existing }.map { (id, vector) -> DocVecEntity(id, vector.toBytes(), minhash = null) })
    }

    /** Dates and size are worked out from the live files when a group is shown, so they are never out of date. */
    private fun group(kind: String, name: String) =
        FileGroupEntity(0, kind, name, userLabel = null, dateFrom = null, dateTo = null, bytes = 0, status = "")

    override suspend fun rename(subjectId: Long, name: String?) = dao.setUserLabel(subjectId, name?.trim()?.takeIf { it.isNotEmpty() })

    override fun observeSubjects(): Flow<List<Subject>> = dao.observeSubjects().map { rows -> rows.map { it.toModel() } }

    override fun observeSubject(id: Long): Flow<SubjectFiles?> =
        combine(dao.observeSubject(id), dao.observeMembers(SUBJECT, id)) { subject, members ->
            subject?.let { SubjectFiles(it.toModel(), members.map { row -> row.toDoc() }) }
        }

    override fun observeCopySets(): Flow<List<CopySetFiles>> = dao.observeMembers(COPIES).map { rows ->
        rows.groupBy { it.groupId }.values.mapNotNull { members ->
            // Without the file to keep, the others are no longer known to be spare.
            val keep = members.firstOrNull { it.reason == KEEP } ?: return@mapNotNull null
            val copies = (members - keep).map { CopyFile(it.toDoc(), CopyMatch.valueOf(it.reason), it.score.toInt()) }
            if (copies.isEmpty()) null else CopySetFiles(keep.toDoc(), copies)
        }
    }

    override fun observeSimilarSets(): Flow<List<List<IndexedDoc>>> = dao.observeMembers(SIMILAR).map { rows ->
        rows.groupBy { it.groupId }.values.filter { it.size > 1 }.map { members -> members.map { it.toDoc() } }
    }

    override suspend fun vectors(): Map<Long, FloatArray> =
        dao.vectors().mapNotNull { row -> row.vector?.let { row.fileId to it.toFloats() } }.toMap()

    private fun MemberRow.toDoc() = IndexedDoc(file.toModel(), doc?.toModel())

    private fun SubjectRow.toModel() = Subject(
        id, userLabel ?: autoLabel, userLabel != null, fileCount, totalBytes, Instant.ofEpochMilli(oldest), Instant.ofEpochMilli(newest),
    )

    private companion object {
        const val SUBJECT = "SUBJECT"
        const val COPIES = "COPIES"
        const val SIMILAR = "SIMILAR"
        const val KEEP = "KEEP"
    }
}

private fun FloatArray.toBytes(): ByteArray =
    ByteBuffer.allocate(size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN).also { it.asFloatBuffer().put(this) }.array()

private fun ByteArray.toFloats(): FloatArray =
    FloatArray(size / Float.SIZE_BYTES).also { ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
