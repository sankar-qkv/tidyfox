package app.tidyfox.ui.review

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.tidyfox.R
import app.tidyfox.actions.FileSafetyViolation

/** Why the actions module refused a plan, in words a user can act on. */
@Composable
fun violationText(violation: FileSafetyViolation): String = when (violation) {
    FileSafetyViolation.EmptyPlan -> stringResource(R.string.violation_empty)
    is FileSafetyViolation.DuplicateEntries -> stringResource(R.string.violation_duplicates)
    is FileSafetyViolation.FavoriteNotPickedByHand ->
        pluralStringResource(R.plurals.violation_favorites, violation.ids.size, violation.ids.size)
    is FileSafetyViolation.NotInPlace -> pluralStringResource(R.plurals.violation_not_in_place, violation.ids.size, violation.ids.size)
    is FileSafetyViolation.PickedFolderIsReadOnly -> stringResource(R.string.violation_read_only)
    is FileSafetyViolation.ProtectedLocation -> stringResource(R.string.violation_protected)
    is FileSafetyViolation.WouldRemoveEveryCopy -> stringResource(R.string.violation_every_copy)
    is FileSafetyViolation.InvalidName -> stringResource(R.string.violation_invalid_name)
    is FileSafetyViolation.DestinationTaken -> stringResource(R.string.violation_destination_taken)
    is FileSafetyViolation.OtherVolume -> stringResource(R.string.violation_other_volume)
    is FileSafetyViolation.NotAZip -> stringResource(R.string.violation_not_zip)
}
