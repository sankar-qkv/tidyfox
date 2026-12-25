package app.tidyfox.ui.common

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.tidyfox.R
import app.tidyfox.ui.theme.MatchNavigationBar
import app.tidyfox.ui.theme.OnDuskTheme

@Composable
fun BackTopBar(title: String, onBack: () -> Unit) = BackTopBar(onBack) { Text(title) }

/** Violet by day and by night, so the status bar above it always has white icons. */
@Composable
fun BackTopBar(onBack: () -> Unit, title: @Composable () -> Unit) {
    MatchNavigationBar()
    OnDuskTheme { VioletBar(onBack, title) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VioletBar(onBack: () -> Unit, title: @Composable () -> Unit) {
    TopAppBar(
        title = title,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.navigate_back))
            }
        },
    )
}
