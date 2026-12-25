package app.tidyfox.ui.groups

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.tidyfox.R
import app.tidyfox.core.db.Subject
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.monthYear
import java.time.Clock

/** A subject counts as old when none of its files was modified in the last twelve months. */
internal fun Subject.isOld(clock: Clock): Boolean = newest < clock.instant().atZone(clock.zone).minusMonths(OLD_MONTHS).toInstant()

private const val OLD_MONTHS = 12L

/** "23 files, 410 MB", and since when an [old] subject has not changed. */
@Composable
internal fun subjectFacts(subject: Subject, old: Boolean): String {
    val files = pluralStringResource(R.plurals.file_count, subject.fileCount, subject.fileCount)
    val size = fileSize(subject.totalBytes)
    return if (old) {
        stringResource(R.string.subject_facts_old, files, size, monthYear(subject.newest, LocalLocale.current.platformLocale))
    } else {
        stringResource(R.string.list_two, files, size)
    }
}
