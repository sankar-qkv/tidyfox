package app.tidyfox.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.tidyfox.notify.OpenRequest
import app.tidyfox.ui.command.CommandRoute
import app.tidyfox.ui.documents.DocumentsRoute
import app.tidyfox.ui.downloads.BetterNamesRoute
import app.tidyfox.ui.downloads.KeepUntilRoute
import app.tidyfox.ui.downloads.NewFilesRoute
import app.tidyfox.ui.file.FileRoute
import app.tidyfox.ui.files.PickFilesRoute
import app.tidyfox.ui.groups.CopiesRoute
import app.tidyfox.ui.groups.SubjectRoute
import app.tidyfox.ui.groups.SubjectsRoute
import app.tidyfox.ui.home.BrowseRoute
import app.tidyfox.ui.home.HomeRoute
import app.tidyfox.ui.home.LargestRoute
import app.tidyfox.ui.home.Place
import app.tidyfox.ui.home.StorageRoute
import app.tidyfox.ui.review.ReviewRoute
import app.tidyfox.ui.search.PageRoute
import app.tidyfox.ui.search.SearchRoute
import app.tidyfox.ui.settings.FolderAccess
import app.tidyfox.ui.settings.SettingsRoute
import app.tidyfox.ui.textindex.TextDetailRoute
import app.tidyfox.ui.textindex.TextIndexRoute
import app.tidyfox.ui.titlecheck.TitleCheckRoute
import app.tidyfox.ui.trash.TrashRoute
import kotlinx.serialization.Serializable

/** Type-safe destinations. Review receives only a draft plan's id; the plan stays in memory. */
sealed interface Destination {
    @Serializable data object Home : Destination

    /** The list of every other place in the app. */
    @Serializable data object Browse : Destination

    /** How much room each kind of file takes. */
    @Serializable data object Storage : Destination

    @Serializable data object Largest : Destination

    @Serializable data object PickFiles : Destination

    @Serializable data class Review(val planId: String) : Destination

    @Serializable data object Trash : Destination

    /** Every file with text, as preview cards. */
    @Serializable data object Documents : Destination

    /** One file's card in full. */
    @Serializable data class File(val fileId: Long) : Destination

    /** What the library is about; [oldOnly] shows just the subjects not modified for a year. */
    @Serializable data class Subjects(val oldOnly: Boolean = false) : Destination

    @Serializable data class Subject(val subjectId: Long) : Destination

    @Serializable data object Copies : Destination

    /** New downloads waiting for an answer. */
    @Serializable data object NewFiles : Destination

    @Serializable data object BetterNames : Destination

    /** Files with a day, the ones whose day has come first. */
    @Serializable data object KeepUntil : Destination

    @Serializable data object Search : Destination

    /** A request in the user's own words; [text] is carried out right away, empty asks for one. */
    @Serializable data class Command(val text: String = "") : Destination

    /** One file at the page a search found. */
    @Serializable data class Page(val fileId: Long, val page: Int, val query: String) : Destination

    /** Debug builds only: what the indexing job read. */
    @Serializable data object Settings : Destination
    @Serializable data object TextIndex : Destination

    @Serializable data class TextDetail(val fileId: Long) : Destination

    /** Debug builds only: mark 100 titles right or wrong. */
    @Serializable data object TitleCheck : Destination
}

@Composable
fun TidyfoxNavHost(
    folders: FolderAccess,
    openRequest: OpenRequest? = null,
    onOpened: () -> Unit = {},
) {
    val nav = rememberNavController()
    val readOnly = !folders.allFiles
    LaunchedEffect(openRequest) {
        val destination = when (openRequest) {
            OpenRequest.NEW_FILES -> Destination.NewFiles
            OpenRequest.KEEP_UNTIL -> Destination.KeepUntil
            null -> return@LaunchedEffect
        }
        nav.navigate(destination) { launchSingleTop = true }
        onOpened()
    }
    NavHost(
        navController = nav,
        startDestination = Destination.Home,
        // A page comes in from the side and leaves the way it came. Going back has to be
        // spelled out, or the library shrinks the page instead.
        enterTransition = { slideIntoContainer(SlideDirection.Start, tween(SLIDE_MILLIS)) },
        exitTransition = { slideOutOfContainer(SlideDirection.Start, tween(SLIDE_MILLIS)) { it / 4 } },
        popEnterTransition = { slideIntoContainer(SlideDirection.End, tween(SLIDE_MILLIS)) { it / 4 } },
        popExitTransition = { slideOutOfContainer(SlideDirection.End, tween(SLIDE_MILLIS)) },
        predictivePopEnterTransition = { slideIntoContainer(SlideDirection.End, tween(SLIDE_MILLIS)) { it / 4 } },
        predictivePopExitTransition = { slideOutOfContainer(SlideDirection.End, tween(SLIDE_MILLIS)) },
    ) {
        composable<Destination.Home> {
            HomeRoute(
                readOnly = readOnly,
                onAllowAllFilesClick = folders.onAllowAllFiles,
                onPickFolderClick = folders.onAdd,
                onCommand = { nav.navigate(Destination.Command(it)) },
                onStorageClick = { nav.navigate(Destination.Storage) },
                onBrowseClick = { nav.navigate(Destination.Browse) },
                onNewFilesClick = { nav.navigate(Destination.NewFiles) },
                onKeepUntilClick = { nav.navigate(Destination.KeepUntil) },
            )
        }
        composable<Destination.Browse> {
            BrowseRoute(readOnly, onBack = { nav.goBack() }, onOpen = { nav.navigate(it.destination()) })
        }
        composable<Destination.Settings> {
            SettingsRoute(folders, onBack = { nav.goBack() }, onTextIndexClick = { nav.navigate(Destination.TextIndex) })
        }
        composable<Destination.Storage> {
            StorageRoute(onBack = { nav.goBack() }, onLargestClick = { nav.navigate(Destination.Largest) })
        }
        composable<Destination.Largest> {
            LargestRoute(onBack = { nav.goBack() }, onFileClick = { nav.navigate(Destination.File(it)) })
        }
        composable<Destination.PickFiles> {
            PickFilesRoute(
                onBack = { nav.goBack() },
                onReview = { planId -> nav.navigate(Destination.Review(planId)) },
            )
        }
        composable<Destination.Review> {
            ReviewRoute(
                onBack = { nav.goBack() },
                onDone = { nav.popBackStack(Destination.Home, inclusive = false) },
            )
        }
        composable<Destination.Trash> {
            TrashRoute(onBack = { nav.goBack() })
        }
        composable<Destination.TextIndex> {
            TextIndexRoute(
                onBack = { nav.goBack() },
                onFileClick = { nav.navigate(Destination.TextDetail(it)) },
                onTitleCheckClick = { nav.navigate(Destination.TitleCheck) },
            )
        }
        composable<Destination.TextDetail> {
            TextDetailRoute(onBack = { nav.goBack() })
        }
        composable<Destination.Documents> {
            DocumentsRoute(onBack = { nav.goBack() }, onFileClick = { nav.navigate(Destination.File(it)) })
        }
        composable<Destination.File> {
            FileRoute(onBack = { nav.goBack() }, onFileClick = { nav.navigate(Destination.File(it)) })
        }
        composable<Destination.Subjects> {
            SubjectsRoute(onBack = { nav.goBack() }, onSubjectClick = { nav.navigate(Destination.Subject(it)) })
        }
        composable<Destination.Subject> {
            SubjectRoute(
                onBack = { nav.goBack() },
                onFileClick = { nav.navigate(Destination.File(it)) },
                onReview = { planId -> nav.navigate(Destination.Review(planId)) },
            )
        }
        composable<Destination.Copies> {
            CopiesRoute(
                onBack = { nav.goBack() },
                onFileClick = { nav.navigate(Destination.File(it)) },
                onReview = { planId -> nav.navigate(Destination.Review(planId)) },
            )
        }
        composable<Destination.NewFiles> {
            NewFilesRoute(onBack = { nav.goBack() }, onFileClick = { nav.navigate(Destination.File(it)) })
        }
        composable<Destination.BetterNames> {
            BetterNamesRoute(onBack = { nav.goBack() }, onFileClick = { nav.navigate(Destination.File(it)) })
        }
        composable<Destination.KeepUntil> {
            KeepUntilRoute(
                onBack = { nav.goBack() },
                onFileClick = { nav.navigate(Destination.File(it)) },
                onReview = { planId -> nav.navigate(Destination.Review(planId)) },
            )
        }
        composable<Destination.Search> {
            SearchRoute(
                onBack = { nav.goBack() },
                onResultClick = { fileId, page, query ->
                    nav.navigate(if (page == null) Destination.File(fileId) else Destination.Page(fileId, page, query))
                },
            )
        }
        composable<Destination.Command> {
            CommandRoute(
                onBack = { nav.goBack() },
                onFileClick = { fileId, page, topic ->
                    nav.navigate(if (page == null) Destination.File(fileId) else Destination.Page(fileId, page, topic))
                },
                onReview = { planId -> nav.navigate(Destination.Review(planId)) },
            )
        }
        composable<Destination.Page> {
            PageRoute(onBack = { nav.goBack() })
        }
        composable<Destination.TitleCheck> {
            TitleCheckRoute(onBack = { nav.goBack() }, onFileClick = { nav.navigate(Destination.File(it)) })
        }
    }
}

private const val SLIDE_MILLIS = 300

private fun Place.destination(): Destination = when (this) {
    Place.SEARCH -> Destination.Search
    Place.DOCUMENTS -> Destination.Documents
    Place.SUBJECTS -> Destination.Subjects()
    Place.NEW_FILES -> Destination.NewFiles
    Place.KEEP_UNTIL -> Destination.KeepUntil
    Place.COPIES -> Destination.Copies
    Place.BETTER_NAMES -> Destination.BetterNames
    Place.OLD_NOTES -> Destination.Subjects(oldOnly = true)
    Place.PICK_FILES -> Destination.PickFiles
    Place.TRASH -> Destination.Trash
    Place.SETTINGS -> Destination.Settings
}
