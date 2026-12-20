package app.tidyfox.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.tidyfox.ui.home.HomeRoute
import app.tidyfox.ui.library.LibraryRoute
import app.tidyfox.ui.review.ReviewRoute
import app.tidyfox.ui.trash.TrashRoute
import kotlinx.serialization.Serializable

/** Type-safe destinations. Arguments are property names, read back from SavedStateHandle. */
sealed interface Destination {
    @Serializable data object Home : Destination

    @Serializable data object Library : Destination

    /** [planId] names a draft in DraftPlans; the property name matches ReviewViewModel.KEY_PLAN_ID. */
    @Serializable data class Review(val planId: String) : Destination

    @Serializable data object Trash : Destination
}

@Composable
fun TidyfoxNavHost(limitedAccess: Boolean, onAllowAllClick: () -> Unit) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Destination.Home) {
        composable<Destination.Home> {
            HomeRoute(
                limitedAccess = limitedAccess,
                onAllowAllClick = onAllowAllClick,
                onPickFilesClick = { nav.navigate(Destination.Library) },
                onTrashClick = { nav.navigate(Destination.Trash) },
            )
        }
        composable<Destination.Library> {
            LibraryRoute(
                onBack = { nav.popBackStack() },
                onReview = { planId -> nav.navigate(Destination.Review(planId)) },
            )
        }
        composable<Destination.Review> {
            ReviewRoute(
                onBack = { nav.popBackStack() },
                // Done returns home past the picker, whose selection no longer applies.
                onDone = { nav.popBackStack(Destination.Home, inclusive = false) },
            )
        }
        composable<Destination.Trash> {
            TrashRoute(onBack = { nav.popBackStack() })
        }
    }
}
