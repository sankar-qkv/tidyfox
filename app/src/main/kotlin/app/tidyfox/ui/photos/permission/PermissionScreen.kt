package app.tidyfox.ui.photos.permission

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import app.tidyfox.R
import app.tidyfox.ui.theme.TidyfoxTheme

/**
 * Explains why Tidyfox needs photo and video access before Android's own
 * prompt appears. Stateless: the caller decides which [prompt] to show and
 * what the buttons do.
 */
@Composable
fun PermissionScreen(
    prompt: PermissionPrompt,
    onAllowClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.permission_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.permission_why),
                style = MaterialTheme.typography.bodyLarge,
            )
            Promise(stringResource(R.string.permission_promise_offline))
            Promise(stringResource(R.string.permission_promise_review))

            Spacer(Modifier.height(8.dp))

            when (prompt) {
                PermissionPrompt.ASK -> Button(
                    onClick = onAllowClick,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.permission_allow))
                }
                PermissionPrompt.OPEN_SETTINGS -> {
                    Text(
                        text = stringResource(R.string.permission_blocked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onOpenSettingsClick,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.permission_open_settings))
                    }
                }
            }
        }
    }
}

@Composable
private fun Promise(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text = "•", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        Text(text = text, style = MaterialTheme.typography.bodyLarge)
    }
}

@PreviewLightDark
@Composable
private fun PermissionScreenAskPreview() {
    TidyfoxTheme(dynamicColor = false) {
        PermissionScreen(prompt = PermissionPrompt.ASK, onAllowClick = {}, onOpenSettingsClick = {})
    }
}

@PreviewLightDark
@Composable
private fun PermissionScreenSettingsPreview() {
    TidyfoxTheme(dynamicColor = false) {
        PermissionScreen(prompt = PermissionPrompt.OPEN_SETTINGS, onAllowClick = {}, onOpenSettingsClick = {})
    }
}
