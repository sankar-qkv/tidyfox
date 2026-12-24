package app.tidyfox.ui.photos

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.tidyfox.ui.navigation.goBack
import app.tidyfox.ui.photos.library.PhotoLibraryRoute
import app.tidyfox.ui.photos.overview.PhotoOverviewRoute
import app.tidyfox.ui.photos.review.PhotoReviewRoute
import app.tidyfox.ui.photos.trash.PhotoTrashRoute
import kotlinx.serialization.Serializable

/** Type-safe destinations. Arguments are property names, read back from SavedStateHandle. */
sealed interface PhotoDestination {
    @Serializable data object Home : PhotoDestination

    @Serializable data object Library : PhotoDestination

    /** [planId] names a draft in PhotoDraftPlans; the property name matches PhotoReviewViewModel.KEY_PLAN_ID. */
    @Serializable data class Review(val planId: String) : PhotoDestination

    @Serializable data object Trash : PhotoDestination
}

@Composable
fun PhotosNavHost(limitedAccess: Boolean, onAllowAllClick: () -> Unit) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = PhotoDestination.Home) {
        composable<PhotoDestination.Home> {
            PhotoOverviewRoute(
                limitedAccess = limitedAccess,
                onAllowAllClick = onAllowAllClick,
                onPickFilesClick = { nav.navigate(PhotoDestination.Library) },
                onTrashClick = { nav.navigate(PhotoDestination.Trash) },
            )
        }
        composable<PhotoDestination.Library> {
            PhotoLibraryRoute(
                onBack = { nav.goBack() },
                onReview = { planId -> nav.navigate(PhotoDestination.Review(planId)) },
            )
        }
        composable<PhotoDestination.Review> {
            PhotoReviewRoute(
                onBack = { nav.goBack() },
                // Done returns home past the picker, whose selection no longer applies.
                onDone = { nav.popBackStack(PhotoDestination.Home, inclusive = false) },
            )
        }
        composable<PhotoDestination.Trash> {
            PhotoTrashRoute(onBack = { nav.goBack() })
        }
    }
}
