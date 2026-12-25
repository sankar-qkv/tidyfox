package app.tidyfox.ui.command

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tidyfox.R
import app.tidyfox.analyzers.command.Command
import app.tidyfox.analyzers.command.CommandAction
import app.tidyfox.analyzers.command.CommandPlace
import app.tidyfox.analyzers.command.CommandType
import app.tidyfox.analyzers.command.DateSpan
import app.tidyfox.analyzers.command.StudyPeriod
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.downloads.dayText
import app.tidyfox.ui.dusk.SheetEdge
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle

/** Every part of the command as a chip: tap the action to change it, or any other part to drop it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Understood(command: Command, dates: DateSpan?, onCorrect: (Command) -> Unit, onChangeStudyStart: () -> Unit) {
    Column(Modifier.padding(horizontal = SheetEdge)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(command.action) { onCorrect(command.copy(action = it)) }
            command.topic?.let { Part(stringResource(R.string.command_about, it)) { onCorrect(command.copy(topic = null)) } }
            command.types.forEach { type -> Part(stringResource(typeLabel(type))) { onCorrect(command.copy(types = command.types - type)) } }
            command.place?.let { Part(stringResource(R.string.command_in, placeLabel(it))) { onCorrect(command.copy(place = null)) } }
            if (command.copiesOnly) Part(stringResource(R.string.command_copies)) { onCorrect(command.copy(copiesOnly = false)) }
            if (command.largestFirst) Part(stringResource(R.string.command_largest)) { onCorrect(command.copy(largestFirst = false)) }
            command.minBytes?.let { Part(stringResource(R.string.command_at_least, fileSize(it))) { onCorrect(command.copy(minBytes = null)) } }
            command.maxBytes?.let { Part(stringResource(R.string.command_at_most, fileSize(it))) { onCorrect(command.copy(maxBytes = null)) } }
            command.period?.let { Part(periodLabel(it)) { onCorrect(command.copy(period = null)) } }
            command.dates?.let { Part(datesLabel(it)) { onCorrect(command.copy(dates = null)) } }
        }
        if (command.period != null && dates != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (dates.from != null && dates.until != null && dates.from!! < dates.until!!) {
                    Text(datesLabel(dates), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 16.dp))
                }
                TextButton(onClick = onChangeStudyStart) { Text(stringResource(R.string.study_change)) }
            }
        }
    }
}

@Composable
private fun ActionChip(action: CommandAction, onChoose: (CommandAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(onClick = { open = true }, label = { Text(stringResource(actionLabel(action))) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CommandAction.entries.filter { it != action }.forEach { other ->
                DropdownMenuItem(
                    text = { Text(stringResource(actionLabel(other))) },
                    onClick = {
                        open = false
                        onChoose(other)
                    },
                )
            }
        }
    }
}

@Composable
private fun Part(text: String, onRemove: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(text) },
        trailingIcon = { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.command_remove_part), Modifier.size(18.dp)) },
    )
}

private fun actionLabel(action: CommandAction): Int = when (action) {
    CommandAction.FIND -> R.string.action_find
    CommandAction.ARCHIVE -> R.string.review_archive
    CommandAction.TRASH -> R.string.review_trash
    CommandAction.MOVE -> R.string.action_move
    CommandAction.RENAME -> R.string.rename_confirm
}

private fun typeLabel(type: CommandType): Int = when (type) {
    CommandType.PDF -> R.string.kind_pdf
    CommandType.SLIDES -> R.string.kind_slides
    CommandType.WORD -> R.string.type_word
    CommandType.TEXT -> R.string.type_text
    CommandType.SHEET -> R.string.type_sheet
    CommandType.ZIP -> R.string.type_zip
    CommandType.IMAGE -> R.string.type_image
    CommandType.VIDEO -> R.string.type_video
    CommandType.AUDIO -> R.string.type_audio
    CommandType.APK -> R.string.type_apk
}

@Composable
private fun placeLabel(place: CommandPlace): String = when (place) {
    CommandPlace.Downloads -> stringResource(R.string.place_downloads)
    CommandPlace.WhatsApp -> stringResource(R.string.place_whatsapp)
    CommandPlace.Telegram -> stringResource(R.string.place_telegram)
    is CommandPlace.Folder -> place.name
}

@Composable
private fun periodLabel(period: StudyPeriod): String = when (period) {
    is StudyPeriod.Semester -> stringResource(R.string.period_semester, period.number)
    is StudyPeriod.Year -> stringResource(R.string.period_year, period.number)
    StudyPeriod.ThisSemester -> stringResource(R.string.period_this_semester)
    StudyPeriod.LastSemester -> stringResource(R.string.period_last_semester)
}

/** The last day that counts is the one before [DateSpan.until]. */
@Composable
private fun datesLabel(dates: DateSpan): String {
    val from = dates.from
    val last = dates.until?.minusDays(1)
    return when {
        from != null && last != null -> stringResource(R.string.dates_between, dayText(from), dayText(last))
        from != null -> stringResource(R.string.dates_from, dayText(from))
        else -> stringResource(R.string.dates_until, dayText(checkNotNull(last)))
    }
}

/** Asks for the month the user's course began. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudyStartDialog(onChoose: (YearMonth) -> Unit, onDismiss: () -> Unit, thisYear: Int = YearMonth.now().year) {
    var year by rememberSaveable { mutableIntStateOf(0) }
    var month by rememberSaveable { mutableIntStateOf(0) }
    val locale = LocalLocale.current.platformLocale
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.study_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.study_body))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (thisYear - YEARS_BACK..thisYear).forEach { FilterChip(selected = it == year, onClick = { year = it }, label = { Text(it.toString()) }) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Month.entries.forEach {
                        FilterChip(selected = it.value == month, onClick = { month = it.value }, label = { Text(it.getDisplayName(TextStyle.SHORT, locale)) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onChoose(YearMonth.of(year, month)) }, enabled = year > 0 && month > 0) { Text(stringResource(R.string.action_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private const val YEARS_BACK = 7
