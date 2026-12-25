package app.tidyfox.ui.dusk

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.style.TextOverflow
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

/** The [title], or the app's own name, with room for one button on either side. */
@Composable
fun DuskTopBar(modifier: Modifier = Modifier, title: String? = null, onBack: (() -> Unit)? = null, action: @Composable () -> Unit = {}) {
    Box(modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp)) {
        if (onBack != null) {
            DuskIconButton(R.drawable.ic_back, stringResource(R.string.navigate_back), onBack, Modifier.align(Alignment.CenterStart))
        }
        if (title == null) {
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_fox), contentDescription = null, Modifier.size(width = 17.dp, height = 25.dp))
                Text(stringResource(R.string.wordmark), style = MaterialTheme.typography.titleLarge)
            }
        } else {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp).semantics { heading() },
            )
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

/** Space at the left and right of everything on a sheet. */
val SheetEdge = 20.dp

/**
 * A slim violet top above a sheet that holds everything to read or tick.
 * [papers] in a row sit beside the back button, with [title] as a headline
 * under them; otherwise the title takes their place.
 */
@Composable
fun DuskSheetScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    papers: Papers = Papers.Loose(0f),
    bottomBar: (@Composable () -> Unit)? = null,
    snackbar: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    MatchNavigationBar()
    val headline = papers is Papers.Row
    Box(modifier.fillMaxSize().duskBackground()) {
        val top = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        PaperField(papers, Modifier.fillMaxSize().windowInsetsPadding(top))
        Column(Modifier.fillMaxSize().windowInsetsPadding(top).imePadding()) {
            OnDuskTheme {
                DuskTopBar(title = if (headline) "" else title, onBack = onBack)
                if (headline || note != null) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (headline) DuskTitle(title, style = MaterialTheme.typography.headlineMedium)
                        if (note != null) {
                            Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            Surface(
                Modifier.fillMaxWidth().weight(1f).consumeWindowInsets(top),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            ) {
                // Clear of the phone's own buttons, which would otherwise lie on top of the text.
                Column(Modifier.navigationBarsPadding()) {
                    Box(Modifier.weight(1f)) { content() }
                    if (bottomBar != null) {
                        Box(Modifier.padding(horizontal = SheetEdge, vertical = 12.dp)) { bottomBar() }
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()) { snackbar() }
    }
}

/** What an empty sheet says instead of a list. */
@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(40.dp),
        )
    }
}
