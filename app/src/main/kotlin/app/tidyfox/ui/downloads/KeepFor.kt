package app.tidyfox.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tidyfox.R
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** How long the user can say a file is needed. */
enum class KeepFor(val months: Long, val label: Int) {
    ONE_MONTH(1, R.string.keep_1_month),
    THREE_MONTHS(3, R.string.keep_3_months),
    SIX_MONTHS(6, R.string.keep_6_months),
    ONE_YEAR(12, R.string.keep_1_year),
    ;

    fun from(today: LocalDate): LocalDate = today.plusMonths(months)
}

/** Today where the user is; the app's clock itself runs in UTC. */
fun Clock.today(): LocalDate = LocalDate.now(withZone(ZoneId.systemDefault()))

private val dayFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

fun dayText(day: LocalDate): String = dayFormat.format(day)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeepChoices(onNoDate: (() -> Unit)? = null, onChoose: (KeepFor) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KeepFor.entries.forEach { choice -> SuggestionChip(onClick = { onChoose(choice) }, label = { Text(stringResource(choice.label)) }) }
        if (onNoDate != null) SuggestionChip(onClick = onNoDate, label = { Text(stringResource(R.string.keep_no_date)) })
    }
}

/** Sets, moves or removes a file's day. */
@Composable
fun KeepDialog(current: LocalDate?, onDismiss: () -> Unit, onChoose: (KeepFor?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.keep_question)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.keep_explain))
                KeepChoices(onChoose = onChoose)
            }
        },
        confirmButton = {
            if (current != null) TextButton(onClick = { onChoose(null) }) { Text(stringResource(R.string.keep_remove)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
