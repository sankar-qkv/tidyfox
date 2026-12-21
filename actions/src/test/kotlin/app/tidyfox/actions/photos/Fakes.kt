package app.tidyfox.actions.photos

import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import app.tidyfox.actions.photos.mediastore.MediaStoreGateway
import app.tidyfox.core.db.ActionJournal
import app.tidyfox.core.db.photo.MediaIndex
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
import app.tidyfox.core.model.photo.MediaItem
import app.tidyfox.core.model.photo.ScanState
import app.tidyfox.core.model.photo.TypeTotal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import org.robolectric.RuntimeEnvironment
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

internal fun media(
    id: Long,
    sizeBytes: Long = 1_000,
    isFavorite: Boolean = false,
    isTrashed: Boolean = false,
) = MediaItem(
    id = id,
    uri = "content://media/external_primary/images/media/$id",
    relativePath = "DCIM/Camera/",
    displayName = "IMG_$id.jpg",
    mimeType = "image/jpeg",
    sizeBytes = sizeBytes,
    dateAdded = Instant.parse("2026-06-01T10:00:00Z"),
    dateModified = Instant.parse("2026-06-01T10:00:00Z"),
    dateTaken = null,
    width = 4000,
    height = 3000,
    bucket = Bucket.CAMERA,
    isFavorite = isFavorite,
    isTrashed = isTrashed,
)

/**
 * MediaStore as the executor sees it. [trashed] maps a uri to its trash
 * state; a uri absent from it does not exist. Tests play the user's part by
 * changing [trashed] between start and finish.
 */
internal class FakeGateway : MediaStoreGateway {
    val trashed = mutableMapOf<String, Boolean>()
    val requests = mutableListOf<Pair<List<String>, Boolean>>()
    var failRequests = false

    /** Called when a dialog is requested, so a test can see the journal at that moment. */
    var onRequest: () -> Unit = {}

    override fun trashRequest(uris: List<String>, trash: Boolean): IntentSender {
        if (failRequests) throw IllegalStateException("MediaStore unavailable")
        onRequest()
        requests += uris to trash
        return PendingIntent.getActivity(RuntimeEnvironment.getApplication(), 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
            .intentSender
    }

    override suspend fun trashState(uris: Collection<String>): Map<String, Boolean> =
        uris.mapNotNull { uri -> trashed[uri]?.let { uri to it } }.toMap()

    /** What the system does when the user confirms the last request. */
    fun userConfirms() {
        val (uris, trash) = requests.last()
        uris.forEach { if (it in trashed) trashed[it] = trash }
    }
}

internal class InMemoryJournal : ActionJournal {
    val rows = MutableStateFlow<List<JournalEntry>>(emptyList())
    private var nextId = 1L

    val all: List<JournalEntry> get() = rows.value

    override suspend fun insert(entries: List<JournalEntry>): List<JournalEntry> {
        val saved = entries.map { it.copy(id = nextId++) }
        rows.value += saved
        return saved
    }

    override suspend fun update(entries: List<JournalEntry>) {
        val byId = entries.associateBy { it.id }
        rows.value = rows.value.map { byId[it.id] ?: it }
    }

    override suspend fun batch(batchId: String) = rows.value.filter { it.batchId == batchId }

    override suspend fun inState(target: JournalTarget, state: JournalState) =
        rows.value.filter { it.target == target && it.state == state }

    override fun observe(target: JournalTarget, type: ActionType, state: JournalState): Flow<List<JournalEntry>> = rows.map { all ->
        all.filter { it.target == target && it.type == type && it.state == state }.sortedByDescending { it.appliedAt }
    }

    override fun observe(target: JournalTarget, states: Set<JournalState>): Flow<List<JournalEntry>> = rows.map { all ->
        all.filter { it.target == target && it.state in states }.sortedByDescending { it.appliedAt }
    }
}

internal class InMemoryIndex : MediaIndex {
    val items = linkedMapOf<Long, MediaItem>()

    override suspend fun allIds() = items.keys.toSet()
    override suspend fun count() = items.size
    override suspend fun find(id: Long) = items[id]
    override suspend fun scanState(volumeName: String): ScanState? = null
    override suspend fun applyScan(upserts: List<MediaItem>, removedIds: Collection<Long>, newStates: Collection<ScanState>) {
        upserts.forEach { items[it.id] = it }
        removedIds.forEach { items.remove(it) }
    }
    override fun observeBucketTotals(): Flow<List<BucketTotal>> = emptyFlow()
    override fun observeTypeTotals(): Flow<List<TypeTotal>> = emptyFlow()
    override fun observeLargest(limit: Int): Flow<List<MediaItem>> = emptyFlow()
    override suspend fun findAll(ids: Collection<Long>) = ids.mapNotNull { items[it] }
    override suspend fun setTrashed(ids: Collection<Long>, trashed: Boolean) {
        ids.forEach { id -> items[id]?.let { items[id] = it.copy(isTrashed = trashed) } }
    }
    override fun observeLibrary(): Flow<List<MediaItem>> = emptyFlow()
}

internal class MutableClock(var now: Instant = Instant.parse("2026-12-21T09:00:00Z")) : Clock() {
    override fun instant(): Instant = now
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this
}
