package app.tidyfox.ui.photos.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.photo.MediaItem
import app.tidyfox.core.model.photo.MediaType
import app.tidyfox.core.model.photo.TypeTotal
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.folderLabel
import app.tidyfox.ui.theme.TidyfoxTheme
import coil3.compose.AsyncImage
import java.time.Instant

/** Home with its ViewModel. */
@Composable
fun PhotoOverviewRoute(
    limitedAccess: Boolean,
    onAllowAllClick: () -> Unit,
    onPickFilesClick: () -> Unit,
    onTrashClick: () -> Unit,
    viewModel: PhotoOverviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PhotoOverviewScreen(
        state = state,
        limitedAccess = limitedAccess,
        onAllowAllClick = onAllowAllClick,
        onPickFilesClick = onPickFilesClick,
        onTrashClick = onTrashClick,
    )
}

/** Storage overview. Stateless, so every state can be previewed and tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoOverviewScreen(
    state: PhotoOverviewUiState,
    limitedAccess: Boolean,
    onAllowAllClick: () -> Unit,
    onPickFilesClick: () -> Unit,
    onTrashClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        IconButton(onClick = onTrashClick) {
                            Icon(painterResource(R.drawable.ic_trash), contentDescription = stringResource(R.string.trash_title))
                        }
                    },
                )
                if (state is PhotoOverviewUiState.Overview && state.isScanning) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().testTag(TAG_SCAN_PROGRESS))
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (limitedAccess) {
                item(key = "limited") { LimitedAccessCard(onAllowAllClick) }
            }
            when (state) {
                PhotoOverviewUiState.Loading -> item(key = "loading") { CenteredProgress() }
                PhotoOverviewUiState.FirstScan -> item(key = "first-scan") {
                    Message(
                        title = stringResource(R.string.home_scanning_title),
                        body = stringResource(R.string.home_scanning_body),
                        showProgress = true,
                    )
                }
                PhotoOverviewUiState.Empty -> item(key = "empty") {
                    Message(
                        title = stringResource(R.string.home_empty_title),
                        body = stringResource(R.string.home_empty_body),
                        showProgress = false,
                    )
                }
                is PhotoOverviewUiState.Overview -> {
                    item(key = "summary") { SummaryCard(state) }
                    item(key = "pick") { PickFilesCard(onPickFilesClick) }
                    item(key = "buckets-title") { SectionTitle(stringResource(R.string.section_buckets)) }
                    items(state.buckets, key = { "bucket-${it.bucket}" }) { bucket ->
                        BucketRow(bucket, share = state.shareOf(bucket))
                    }
                    item(key = "largest-title") { SectionTitle(stringResource(R.string.section_largest)) }
                    items(state.largest, key = { "file-${it.id}" }) { file -> LargeFileRow(file) }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(state: PhotoOverviewUiState.Overview) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.overview_total_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = fileSize(state.totalBytes), style = MaterialTheme.typography.displaySmall)
            Text(
                text = pluralStringResource(R.plurals.file_count, state.totalFiles, state.totalFiles),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                TypeStat(stringResource(R.string.overview_photos), state.photos)
                TypeStat(stringResource(R.string.overview_videos), state.videos)
            }
        }
    }
}

@Composable
private fun PickFilesCard(onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.pick_card_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.pick_card_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onClick, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.pick_card_action))
            }
        }
    }
}

@Composable
private fun TypeStat(label: String, total: TypeTotal?) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(fileSize(total?.totalBytes ?: 0), style = MaterialTheme.typography.titleMedium)
        Text(
            pluralStringResource(R.plurals.file_count, total?.fileCount ?: 0, total?.fileCount ?: 0),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BucketRow(bucket: BucketTotal, share: Float) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = stringResource(bucket.bucket.labelRes),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Text(text = fileSize(bucket.totalBytes), style = MaterialTheme.typography.titleSmall)
        }
        ShareBar(share)
        Text(
            text = pluralStringResource(R.plurals.file_count, bucket.fileCount, bucket.fileCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ShareBar(share: Float) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            Modifier
                .fillMaxWidth(share)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
private fun LargeFileRow(file: MediaItem) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = file.uri,
            // The file name is right beside it, so the thumbnail is decorative.
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(56.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = file.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            val details = buildList {
                if (file.type == MediaType.VIDEO) add(stringResource(R.string.video_label))
                add(folderLabel(file.relativePath))
            }.joinToString(" · ")
            Text(
                text = details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(text = fileSize(file.sizeBytes), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp).semantics { heading() },
    )
}

@Composable
private fun Message(title: String, body: String, showProgress: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showProgress) CircularProgressIndicator()
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CenteredProgress() {
    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun LimitedAccessCard(onAllowAllClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.limited_access_body),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onAllowAllClick, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.limited_access_allow_all))
            }
        }
    }
}

internal const val TAG_SCAN_PROGRESS = "scan-progress"

@PreviewLightDark
@Composable
private fun PhotoOverviewPreview() {
    val now = Instant.parse("2026-12-20T10:00:00Z")
    fun file(id: Long, name: String, size: Long, mime: String, path: String, bucket: Bucket) = MediaItem(
        id = id, uri = "content://media/external_primary/images/media/$id", relativePath = path,
        displayName = name, mimeType = mime, sizeBytes = size, dateAdded = now, dateModified = now,
        dateTaken = now, width = 4000, height = 3000, bucket = bucket, isFavorite = false, isTrashed = false,
    )
    TidyfoxTheme(dynamicColor = false) {
        PhotoOverviewScreen(
            state = PhotoOverviewUiState.Overview(
                totalBytes = 41_300_000_000,
                totalFiles = 12_480,
                photos = TypeTotal(MediaType.IMAGE, 11_900, 18_200_000_000),
                videos = TypeTotal(MediaType.VIDEO, 580, 23_100_000_000),
                buckets = listOf(
                    BucketTotal(Bucket.CAMERA, 6_200, 24_000_000_000),
                    BucketTotal(Bucket.WHATSAPP, 4_100, 11_500_000_000),
                    BucketTotal(Bucket.SCREENSHOTS, 1_900, 1_800_000_000),
                    BucketTotal(Bucket.OTHER, 280, 4_000_000_000),
                ),
                largest = listOf(
                    file(1, "VID_20261102_183012.mp4", 2_400_000_000, "video/mp4", "DCIM/Camera/", Bucket.CAMERA),
                    file(2, "VID-20261015-WA0004.mp4", 890_000_000, "video/mp4",
                        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/", Bucket.WHATSAPP),
                ),
                isScanning = true,
            ),
            limitedAccess = false,
            onAllowAllClick = {},
            onPickFilesClick = {},
            onTrashClick = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun PhotoOverviewFirstScanPreview() {
    TidyfoxTheme(dynamicColor = false) {
        PhotoOverviewScreen(
            state = PhotoOverviewUiState.FirstScan,
            limitedAccess = true,
            onAllowAllClick = {},
            onPickFilesClick = {},
            onTrashClick = {},
        )
    }
}
