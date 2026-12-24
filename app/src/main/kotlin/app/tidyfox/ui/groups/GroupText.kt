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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A subject counts as old when none of its files was modified in the last twelve months. */
internal fun Subject.isOld(clock: Clock): Boolean = newest < clock.instant().atZone(clock.zone).minusMonths(OLD_MONTHS).toInstant()

private const val OLD_MONTHS = 12L

/** "23 files · 410 MB · not modified since Nov 2024", or "… · modified Aug to Nov 2024" while it is in use. */
@Composable
internal fun subjectFacts(subject: Subject, old: Boolean): String {
    val locale = LocalLocale.current.platformLocale
    val files = pluralStringResource(R.plurals.file_count, subject.fileCount, subject.fileCount)
    val size = fileSize(subject.totalBytes)
    return if (old) {
        stringResource(R.string.subject_facts_old, files, size, monthYear(subject.newest, locale))
    } else {
        stringResource(R.string.subject_facts, files, size, monthRange(subject.oldest, subject.newest))
    }
}

/** "Nov 2024", "Aug to Nov 2024" or "Aug 2023 to Nov 2024". */
@Composable
private fun monthRange(from: Instant, to: Instant): String {
    val locale = LocalLocale.current.platformLocale
    val zone = ZoneId.systemDefault()
    val last = monthYear(to, locale)
    if (monthYear(from, locale) == last) return last
    val sameYear = from.atZone(zone).year == to.atZone(zone).year
    val first = if (sameYear) DateTimeFormatter.ofPattern("MMM", locale).format(from.atZone(zone)) else monthYear(from, locale)
    return stringResource(R.string.month_range, first, last)
}
