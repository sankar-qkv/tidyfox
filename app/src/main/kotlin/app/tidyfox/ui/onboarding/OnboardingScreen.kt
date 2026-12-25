package app.tidyfox.ui.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import app.tidyfox.R
import app.tidyfox.ui.dusk.WideButton
import app.tidyfox.ui.dusk.duskBackground
import app.tidyfox.ui.theme.MatchNavigationBar
import app.tidyfox.ui.theme.OnDuskTheme
import app.tidyfox.ui.theme.TidyfoxTheme

/**
 * Explains all-files access before asking for it, and offers the folder
 * picker to anyone who would rather not give it.
 */
@Composable
fun OnboardingScreen(onAllowAllFilesClick: () -> Unit, onPickFolderClick: () -> Unit) = OnDuskTheme {
    MatchNavigationBar()
    Box(Modifier.fillMaxSize().duskBackground()) {
        Column(
            Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Image(painterResource(R.drawable.ic_fox), contentDescription = null, Modifier.padding(top = 24.dp).size(width = 52.dp, height = 77.dp))
            Text(
                stringResource(R.string.onboarding_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.onboarding_why), style = MaterialTheme.typography.bodyLarge)
            Point(R.string.onboarding_point_offline_title, R.string.onboarding_point_offline_body)
            Point(R.string.onboarding_point_read_title, R.string.onboarding_point_read_body)
            Point(R.string.onboarding_point_safe_title, R.string.onboarding_point_safe_body)
            Spacer(Modifier.height(8.dp))
            WideButton(onAllowAllFilesClick) {
                Text(stringResource(R.string.onboarding_allow_all_files))
            }
            WideButton(onPickFolderClick, colors = ButtonDefaults.filledTonalButtonColors()) {
                Text(stringResource(R.string.onboarding_pick_folder))
            }
            Text(
                stringResource(R.string.onboarding_pick_folder_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Point(title: Int, body: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@PreviewLightDark
@Composable
private fun OnboardingPreview() = TidyfoxTheme { OnboardingScreen({}, {}) }
