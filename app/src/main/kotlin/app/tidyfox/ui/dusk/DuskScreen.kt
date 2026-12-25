package app.tidyfox.ui.dusk

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.tidyfox.R
import app.tidyfox.ui.theme.Dusk
import app.tidyfox.ui.theme.MatchNavigationBar
import app.tidyfox.ui.theme.OnDuskTheme

/** The violet every main screen lies on: darkest behind the words, lighter towards the edges. */
fun Modifier.duskBackground(): Modifier = drawBehind {
    drawRect(Dusk.Field)
    drawRect(
        Brush.radialGradient(
            0f to Dusk.Deep, 0.15f to Dusk.Deep, 0.55f to Dusk.Field, 1f to Dusk.Glow,
            center = Offset(size.width / 2, size.height * 0.46f),
            radius = size.height * 0.62f,
        ),
    )
}

/** The name, with room for one button on either side. */
@Composable
fun DuskTopBar(modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, action: @Composable () -> Unit = {}) {
    Box(modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp)) {
        if (onBack != null) {
            DuskIconButton(R.drawable.ic_back, stringResource(R.string.navigate_back), onBack, Modifier.align(Alignment.CenterStart))
        }
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_fox), contentDescription = null, Modifier.size(width = 17.dp, height = 25.dp))
            Text(stringResource(R.string.wordmark), style = MaterialTheme.typography.titleLarge)
        }
        Box(Modifier.align(Alignment.CenterEnd)) { action() }
    }
}

@Composable
fun DuskIconButton(icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        shape = RoundedCornerShape(15.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(),
    ) { Icon(painterResource(icon), contentDescription = label) }
}

/** The wide button at the foot of a screen. */
@Composable
fun WideButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable () -> Unit,
) {
    Button(onClick, modifier.fillMaxWidth().height(58.dp), enabled, shape = RoundedCornerShape(19.dp), colors = colors) { content() }
}

/** What a screen is about, in one sentence; read out again when it changes. */
@Composable
fun DuskTitle(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.displaySmall) {
    Text(
        text,
        style = style.copy(lineBreak = LineBreak.Heading),
        textAlign = TextAlign.Center,
        modifier = modifier.semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        },
    )
}

/**
 * A sentence on the violet above a sheet that holds everything to read or
 * tick. Sheets of paper line up over the sentence when [papers] is a row.
 */
@Composable
fun DuskSheetScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    papers: Papers = Papers.Loose(0.45f),
    bottomBar: (@Composable () -> Unit)? = null,
    snackbar: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    MatchNavigationBar()
    BoxWithConstraints(modifier.fillMaxSize().duskBackground()) {
        // On a short screen the list needs the room more than the picture does.
        val roomy = maxHeight >= 600.dp
        val top = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        PaperField(if (roomy || papers !is Papers.Row) papers else Papers.Loose(0.3f), Modifier.fillMaxSize().windowInsetsPadding(top))
        Column(Modifier.fillMaxSize().windowInsetsPadding(top).imePadding()) {
            OnDuskTheme {
                DuskTopBar(onBack = onBack)
                Column(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (roomy && papers is Papers.Row && papers.count > 0) Spacer(Modifier.height(64.dp))
                    DuskTitle(title, style = MaterialTheme.typography.headlineMedium)
                    if (note != null) {
                        Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
            Surface(
                Modifier.fillMaxWidth().weight(1f).consumeWindowInsets(top),
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            ) {
                // Clear of the phone's own buttons, which would otherwise lie on top of the text.
                Column(Modifier.navigationBarsPadding()) {
                    Box(Modifier.weight(1f)) { content() }
                    if (bottomBar != null) {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { bottomBar() }
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()) { snackbar() }
    }
}
