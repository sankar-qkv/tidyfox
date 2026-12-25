package app.tidyfox.ui.dusk

import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tidyfox.R
import app.tidyfox.ui.theme.Dusk
import kotlinx.coroutines.delay

/**
 * Where a request is typed. Sending an empty one only brings up the keyboard.
 * While it is empty it invites the user's own words, then takes turns showing [hints].
 */
@Composable
fun AskField(text: String, onTextChange: (String) -> Unit, onSend: (String) -> Unit, modifier: Modifier = Modifier, hints: List<String> = emptyList()) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun send() {
        if (text.isBlank()) {
            focus.requestFocus()
        } else {
            keyboard?.hide()
            onSend(text)
        }
    }
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    TextField(
        value = text,
        onValueChange = onTextChange,
        placeholder = { Hint(hints, turning = text.isEmpty()) },
        trailingIcon = {
            FilledIconButton(
                onClick = ::send,
                modifier = Modifier.padding(end = 6.dp).size(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Dusk.Lit, contentColor = Dusk.Ink),
            ) { Icon(painterResource(R.drawable.ic_send), contentDescription = stringResource(R.string.command_go)) }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { send() }),
        singleLine = true,
        shape = RoundedCornerShape(20.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = modifier.fillMaxWidth().focusRequester(focus).testTag("command"),
    )
}

@Composable
private fun Hint(hints: List<String>, turning: Boolean) {
    val invitation = stringResource(R.string.command_hint)
    // Someone who turned animations off gets the first hint and nothing that moves.
    val still = Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var turn by remember { mutableIntStateOf(0) }
    LaunchedEffect(turning, still, hints) {
        while (turning && !still && hints.isNotEmpty()) {
            delay(HINT_MILLIS)
            turn = (turn + 1) % (hints.size + 1)
        }
    }
    val shown = if (turn == 0) invitation else stringResource(R.string.home_hint_example, hints[turn - 1])
    Crossfade(shown, Modifier.clearAndSetSemantics { contentDescription = invitation }, animationSpec = tween(500), label = "hint") { hint ->
        Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private const val HINT_MILLIS = 3_500L
