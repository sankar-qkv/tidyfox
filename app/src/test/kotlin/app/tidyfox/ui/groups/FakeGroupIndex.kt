package app.tidyfox.ui.groups

import app.tidyfox.core.db.CopySetFiles
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.GroupInput
import app.tidyfox.core.db.NewCopySet
import app.tidyfox.core.db.NewSubject
import app.tidyfox.core.db.SavedSubject
import app.tidyfox.core.db.Subject
import app.tidyfox.core.db.SubjectFiles
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.IndexedDoc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.time.Instant

internal fun subject(id: Long, name: String, newest: String, files: Int = 3, named: Boolean = false) =
    Subject(id, name, named, files, 1_000, Instant.parse("2024-08-10T00:00:00Z"), Instant.parse("${newest}T00:00:00Z"))

internal class FakeGroupIndex(subjects: List<SubjectFiles> = emptyList(), sets: List<CopySetFiles> = emptyList()) : GroupIndex {
    val subjects = MutableStateFlow(subjects)
    val sets = MutableStateFlow(sets)
    val similar = MutableStateFlow(emptyList<List<IndexedDoc>>())
    val renamed = mutableListOf<Pair<Long, String?>>()

    override fun observeSubjects() = subjects.map { all -> all.map { it.subject } }
    override fun observeSubject(id: Long) = subjects.map { all -> all.firstOrNull { it.subject.id == id } }
    override fun observeCopySets() = sets
    override fun observeSimilarSets() = similar
    override suspend fun rename(subjectId: Long, name: String?) {
        renamed += subjectId to name
    }

    override suspend fun libraryStamp() = ""
    override suspend fun inputs() = emptyList<GroupInput>()
    override suspend fun unhashedSizeTwins() = emptyList<FileItem>()
    override suspend fun saveContentHash(file: FileItem, sha256: String) = Unit
    override suspend fun savedSubjects() = emptyList<SavedSubject>()
    override suspend fun save(subjects: List<NewSubject>, copies: List<NewCopySet>, similar: List<List<Long>>, vectors: Map<Long, FloatArray>) = Unit
    override suspend fun vectors() = emptyMap<Long, FloatArray>()
}
