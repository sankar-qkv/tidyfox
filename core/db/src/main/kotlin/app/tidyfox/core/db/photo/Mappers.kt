package app.tidyfox.core.db.photo

import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.photo.MediaItem
import app.tidyfox.core.model.photo.ScanState
import app.tidyfox.core.model.photo.TypeTotal
import java.time.Instant

internal fun MediaItem.toEntity() = MediaEntity(
    id = id,
    uri = uri,
    relativePath = relativePath,
    displayName = displayName,
    mimeType = mimeType,
    mediaType = type,
    sizeBytes = sizeBytes,
    dateAdded = dateAdded.toEpochMilli(),
    dateModified = dateModified.toEpochMilli(),
    dateTaken = dateTaken?.toEpochMilli(),
    width = width,
    height = height,
    bucket = bucket,
    isFavorite = isFavorite,
    isTrashed = isTrashed,
)

internal fun MediaEntity.toModel() = MediaItem(
    id = id,
    uri = uri,
    relativePath = relativePath,
    displayName = displayName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    dateAdded = Instant.ofEpochMilli(dateAdded),
    dateModified = Instant.ofEpochMilli(dateModified),
    dateTaken = dateTaken?.let(Instant::ofEpochMilli),
    width = width,
    height = height,
    bucket = bucket,
    isFavorite = isFavorite,
    isTrashed = isTrashed,
)

internal fun ScanState.toEntity() = ScanStateEntity(
    volumeName = volumeName,
    mediaStoreVersion = mediaStoreVersion,
    lastGeneration = lastGeneration,
    lastFullScanAt = lastFullScanAt.toEpochMilli(),
)

internal fun ScanStateEntity.toModel() = ScanState(
    volumeName = volumeName,
    mediaStoreVersion = mediaStoreVersion,
    lastGeneration = lastGeneration,
    lastFullScanAt = Instant.ofEpochMilli(lastFullScanAt),
)

internal fun BucketTotalRow.toModel() = BucketTotal(bucket, fileCount, totalBytes)

internal fun TypeTotalRow.toModel() = TypeTotal(mediaType, fileCount, totalBytes)
