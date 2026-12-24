package app.tidyfox.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.tidyfox.BuildConfig
import app.tidyfox.ui.documents.DocumentsRoute
import app.tidyfox.ui.file.FileRoute
import app.tidyfox.ui.files.PickFilesRoute
import app.tidyfox.ui.home.HomeRoute
import app.tidyfox.ui.review.ReviewRoute
import app.tidyfox.ui.search.PageRoute
import app.tidyfox.ui.search.SearchRoute
import app.tidyfox.ui.textindex.TextDetailRoute
import app.tidyfox.ui.textindex.TextIndexRoute
import app.tidyfox.ui.titlecheck.TitleCheckRoute
import app.tidyfox.ui.trash.TrashRoute
import kotlinx.serialization.Serializable

/** Type-safe destinations. Review receives only a draft plan's id; the plan stays in memory. */
sealed interface Destination {
    @Serializable data object Home : Destination

    @Serializable data object PickFiles : Destination

    @Serializable data class Review(val planId: String) : Destination

    @Serializable data object Trash : Destination

    /** Every file with text, as preview cards. */
    @Serializable data object Documents : Destination

    /** One file's card in full. */
    @Serializable data class File(val fileId: Long) : Destination

    @Serializable data object Search : Destination

    /** One file at the page a search found. */
    @Serializable data class Page(val fileId: Long, val page: Int, val query: String) : Destination

    /** Debug builds only: what the indexing job read. */
    @Serializable data object TextIndex : Destination

    @Serializable data class TextDetail(val fileId: Long) : Destination

    /** Debug builds only: mark 100 titles right or wrong. */
    @Serializable data object TitleCheck : Destination
}

@Composable
fun TidyfoxNavHost(readOnly: Boolean, onAllowAllFilesClick: () -> Unit, onPickFolderClick: () -> Unit) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Destination.Home) {
        composable<Destination.Home> {
            HomeRoute(
                readOnly = readOnly,
                onAllowAllFilesClick = onAllowAllFilesClick,
                onPickFolderClick = onPickFolderClick,
                onPickFilesClick = { nav.navigate(Destination.PickFiles) },
                onTrashClick = { nav.navigate(Destination.Trash) },
                onDocumentsClick = { nav.navigate(Destination.Documents) },
                onFileClick = { nav.navigate(Destination.File(it)) },
                onSearchClick = { nav.navigate(Destination.Search) },
                onTextIndexClick = if (BuildConfig.DEBUG) ({ nav.navigate(Destination.TextIndex) }) else null,
            )
        }
        composable<Destination.PickFiles> {
            PickFilesRoute(
                onBack = { nav.popBackStack() },
                onReview = { planId -> nav.navigate(Destination.Review(planId)) },
            )
        }
        composable<Destination.Review> {
            ReviewRoute(
                onBack = { nav.popBackStack() },
                onDone = { nav.popBackStack(Destination.Home, inclusive = false) },
            )
        }
        composable<Destination.Trash> {
            TrashRoute(onBack = { nav.popBackStack() })
        }
        composable<Destination.TextIndex> {
            TextIndexRoute(
                onBack = { nav.popBackStack() },
                onFileClick = { nav.navigate(Destination.TextDetail(it)) },
                onTitleCheckClick = { nav.navigate(Destination.TitleCheck) },
            )
        }
        composable<Destination.TextDetail> {
            TextDetailRoute(onBack = { nav.popBackStack() })
        }
        composable<Destination.Documents> {
            DocumentsRoute(onBack = { nav.popBackStack() }, onFileClick = { nav.navigate(Destination.File(it)) })
        }
        composable<Destination.File> {
            FileRoute(onBack = { nav.popBackStack() })
        }
        composable<Destination.Search> {
            SearchRoute(
                onBack = { nav.popBackStack() },
                onResultClick = { fileId, page, query ->
                    nav.navigate(if (page == null) Destination.File(fileId) else Destination.Page(fileId, page, query))
                },
            )
        }
        composable<Destination.Page> {
            PageRoute(onBack = { nav.popBackStack() })
        }
        composable<Destination.TitleCheck> {
            TitleCheckRoute(onBack = { nav.popBackStack() }, onFileClick = { nav.navigate(Destination.File(it)) })
        }
    }
}
