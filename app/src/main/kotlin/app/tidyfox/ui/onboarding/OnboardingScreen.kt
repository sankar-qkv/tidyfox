package app.tidyfox.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.tidyfox.R
import app.tidyfox.ui.dusk.DuskTitle
import app.tidyfox.ui.dusk.DuskTopBar
import app.tidyfox.ui.dusk.PaperField
import app.tidyfox.ui.dusk.Papers
import app.tidyfox.ui.dusk.WideButton
import app.tidyfox.ui.dusk.duskBackground
import app.tidyfox.ui.theme.MatchNavigationBar
import app.tidyfox.ui.theme.OnDuskTheme
import app.tidyfox.ui.theme.TidyfoxTheme

/**
 * Says what Tidyfox is for, then why it needs all-files access before asking
 * for it. Anyone who would rather not give that can pick folders.
 */
@Composable
fun OnboardingScreen(onAllowAllFilesClick: () -> Unit, onPickFolderClick: () -> Unit) = OnDuskTheme {
    MatchNavigationBar()
    var asking by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = asking) { asking = false }
    Box(Modifier.fillMaxSize().duskBackground()) {
        PaperField(if (asking) Papers.Loose(0f) else Papers.Loose(), Modifier.fillMaxSize())
        AnimatedContent(
            asking,
            transitionSpec = {
                val direction = if (targetState) SlideDirection.Start else SlideDirection.End
                slideIntoContainer(direction) togetherWith slideOutOfContainer(direction)
            },
            label = "step",
        ) { access ->
            if (access) {
                AccessStep(onBack = { asking = false }, onAllowAllFilesClick, onPickFolderClick)
            } else {
                WelcomeStep(onStartClick = { asking = true })
            }
        }
    }
}

@Composable
private fun WelcomeStep(onStartClick: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        DuskTopBar()
        Middle {
            Image(painterResource(R.drawable.ic_fox), contentDescription = null, Modifier.padding(bottom = 28.dp).size(width = 73.dp, height = 108.dp))
            DuskTitle(stringResource(R.string.onboarding_title), Modifier.widthIn(max = 320.dp))
            Quiet(R.string.onboarding_body, Modifier.padding(top = 14.dp).widthIn(max = 300.dp))
        }
        WideButton(onStartClick, Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) { Text(stringResource(R.string.onboarding_start)) }
    }
}

@Composable
private fun AccessStep(onBack: () -> Unit, onAllowAllFilesClick: () -> Unit, onPickFolderClick: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        DuskTopBar(onBack = onBack)
        Middle {
            DuskTitle(stringResource(R.string.onboarding_access_title), Modifier.widthIn(max = 320.dp))
            Column(Modifier.padding(top = 40.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(26.dp)) {
                Point(R.string.onboarding_point_offline_title, R.string.onboarding_point_offline_body)
                Point(R.string.onboarding_point_read_title, R.string.onboarding_point_read_body)
                Point(R.string.onboarding_point_safe_title, R.string.onboarding_point_safe_body)
            }
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Quiet(R.string.onboarding_allow_note, Modifier.padding(bottom = 16.dp))
            WideButton(onAllowAllFilesClick) { Text(stringResource(R.string.onboarding_allow_all_files)) }
            TextButton(onPickFolderClick, Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.onboarding_pick_folder)) }
            Quiet(R.string.onboarding_pick_folder_note)
        }
    }
}

/** Everything between the top bar and the buttons: centered, or scrolling where the text is large. */
@Composable
private fun ColumnScope.Middle(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
private fun Quiet(text: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(text),
        modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun Point(title: Int, body: Int) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Quiet(body)
    }
}

@Preview
@Composable
private fun OnboardingPreview() = TidyfoxTheme { OnboardingScreen({}, {}) }
