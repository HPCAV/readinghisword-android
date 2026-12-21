package com.readinghisword.app.ui.nav

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.readinghisword.app.ui.bible.BibleHomeScreen
import com.readinghisword.app.ui.bible.ChapterGridScreen
import com.readinghisword.app.ui.bible.ChapterScreen
import com.readinghisword.app.ui.study.passage.PassageStudyScreen
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.lessons.LessonScreen
import com.readinghisword.app.ui.lessons.LessonsHomeScreen
import com.readinghisword.app.ui.lessons.SeriesScreen
import com.readinghisword.app.ui.more.AboutScreen
import com.readinghisword.app.ui.more.DisplayScreen
import com.readinghisword.app.ui.more.DownloadsScreen
import com.readinghisword.app.ui.more.LanguageScreen
import com.readinghisword.app.ui.more.LicensesScreen
import com.readinghisword.app.ui.more.MoreScreen
import com.readinghisword.app.ui.notes.NotesScreen
import com.readinghisword.app.ui.notes.YourDataScreen
import com.readinghisword.app.ui.sermons.SermonRoutes
import com.readinghisword.app.ui.sermons.SermonRoutes.sermonGraph
import com.readinghisword.app.ui.today.McheyneScreen
import com.readinghisword.app.ui.today.PlanSetupScreen
import com.readinghisword.app.ui.today.SeriesPlanScreen
import com.readinghisword.app.ui.today.TodayScreen

private object Routes {
    const val TODAY = "today"
    const val LESSONS = "lessons"
    const val SERIES = "series/{slug}"
    const val LESSON = "lesson/{id}"
    const val BIBLE = "bible"
    const val CHAPTERS = "chapters/{book}"
    const val READ = "read/{book}/{chapter}?v={v}"
    const val STUDY = "study/{book}/{chapter}?v={v}"
    const val NOTES = "notes"
    const val MORE = "more"
    const val LANGUAGE = "more/language"
    const val DISPLAY = "more/display"
    const val DOWNLOADS = "more/downloads"
    const val ABOUT = "more/about"
    const val LICENSES = "more/licenses"
    const val DATA_FROM_NOTES = "notes/data"
    const val DATA_FROM_MORE = "more/data"
    const val PLAN = "plan"
    const val PLAN_SETUP = "plan/setup?series={series}"
    const val MCHEYNE = "plan/mcheyne"

    fun series(slug: String) = "series/$slug"
    fun lesson(id: String) = "lesson/$id"
    fun chapters(book: String) = "chapters/$book"
    fun read(book: String, chapter: Int, v: Int = 0) = "read/$book/$chapter?v=$v"
    fun study(book: String, chapter: Int, v: Int = 0) = "study/$book/$chapter?v=$v"
    fun planSetup(series: String? = null) = "plan/setup" + (series?.let { "?series=$it" } ?: "")
}

private fun tabFor(route: String?): Destination = when {
    route == null -> Destination.Today
    route.startsWith("lesson") || route.startsWith("series") -> Destination.Lessons
    route.startsWith("bible") || route.startsWith("chapters") || route.startsWith("read") || route.startsWith("study") -> Destination.Bible
    route.startsWith("notes") -> Destination.Notes
    route.startsWith("more") -> Destination.More
    else -> Destination.Today
}

private fun rootFor(d: Destination) = when (d) {
    Destination.Today -> Routes.TODAY
    Destination.Lessons -> Routes.LESSONS
    Destination.Bible -> Routes.BIBLE
    Destination.Notes -> Routes.NOTES
    Destination.More -> Routes.MORE
}

/**
 * Top level: bottom bar on phones, navigation rail on tablets and Chromebooks (NavigationSuiteScaffold
 * picks by window size). One back stack; each tab keeps its place when you switch away and back.
 */
@Composable
fun AppScaffold(link: android.net.Uri? = null, onLinkHandled: () -> Unit = {}) {
    val nav = rememberNavController()
    val app = rhwApp()
    // A readinghisword.com link the reader tapped: go to the matching screen (SiteLinks), on top of Today.
    androidx.compose.runtime.LaunchedEffect(link) {
        if (link == null) return@LaunchedEffect
        SiteLinks.route(link, app.content, app.refData)?.let { route ->
            nav.navigate(route) { launchSingleTop = true }
        }
        onLinkHandled()
    }
    val entry by nav.currentBackStackEntryAsState()
    val current = tabFor(entry?.destination?.route)
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            Destination.entries.forEach { d ->
                item(
                    selected = d == current,
                    onClick = {
                        // Tapping the current tab goes back to its top. A screen opened from another tab
                        // (a lesson from Today, a verse from Notes) has no such top below it: go there instead.
                        if (d != current || !nav.popBackStack(rootFor(d), inclusive = false)) {
                            nav.navigate(rootFor(d)) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    icon = { Icon(d.icon, contentDescription = null) },
                    label = { Text(stringResource(d.label)) },
                )
            }
        },
    ) {
        AppNavHost(nav)
    }
}

@Composable
private fun AppNavHost(nav: NavHostController) {
    val content = rhwApp().content
    val openLesson: (String) -> Unit = { nav.navigate(Routes.lesson(it)) }
    val openSeries: (String) -> Unit = { nav.navigate(Routes.series(it)) }
    val openPassage: (String, Int, Int) -> Unit = { b, c, v -> nav.navigate(Routes.read(b, c, v)) }
    NavHost(nav, startDestination = Routes.TODAY) {
        composable(Routes.TODAY) {
            TodayScreen(
                onLesson = openLesson,
                onChapter = { b, c -> openPassage(b, c, 0) },
                onSeries = openSeries,
                onPlan = { nav.navigate(Routes.PLAN) },
                onMcheyne = { nav.navigate(Routes.MCHEYNE) },
            )
        }
        // Reading plans, under Today (the website's #/app/today).
        composable(Routes.PLAN) {
            SeriesPlanScreen(
                onBack = { nav.popBackStack() },
                onChange = { nav.navigate(Routes.planSetup()) },
                onLesson = openLesson,
                onPassage = openPassage,
                onMcheyne = { nav.navigate(Routes.MCHEYNE) },
            )
        }
        composable(Routes.PLAN_SETUP, listOf(navArgument("series") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
            PlanSetupScreen(
                preSeries = e.arguments?.getString("series"),
                onBack = { nav.popBackStack() },
                onDone = {
                    // Back to the plan: the one below, or a new one when setup came from a series page.
                    if (!nav.popBackStack(Routes.PLAN, inclusive = false)) {
                        nav.navigate(Routes.PLAN) { popUpTo(Routes.PLAN_SETUP) { inclusive = true } }
                    }
                },
            )
        }
        composable(Routes.MCHEYNE) { McheyneScreen(onBack = { nav.popBackStack() }, onPassage = openPassage) }
        composable(Routes.LESSONS) { LessonsHomeScreen(onSeries = openSeries, onLesson = openLesson, onPassage = openPassage) }
        composable(Routes.SERIES, listOf(navArgument("slug") { type = NavType.StringType })) { e ->
            SeriesScreen(
                e.arguments?.getString("slug").orEmpty(),
                onBack = { nav.popBackStack() },
                onLesson = openLesson,
                onStartPlan = { slug -> nav.navigate(Routes.planSetup(slug)) },
            )
        }
        composable(Routes.LESSON, listOf(navArgument("id") { type = NavType.StringType })) { e ->
            LessonScreen(
                e.arguments?.getString("id").orEmpty(),
                onBack = { nav.popBackStack() },
                onLesson = { id ->
                    nav.navigate(Routes.lesson(id)) { popUpTo(Routes.LESSON) { inclusive = true } }
                },
                onPassage = openPassage,
                onBookPicker = { b -> nav.navigate(Routes.chapters(b)) },
            )
        }
        composable(Routes.BIBLE) { BibleHomeScreen(onBook = { nav.navigate(Routes.chapters(it)) }, onPassage = openPassage) }
        composable(Routes.CHAPTERS, listOf(navArgument("book") { type = NavType.StringType })) { e ->
            val book = e.arguments?.getString("book").orEmpty()
            ChapterGridScreen(book, onBack = { nav.popBackStack() }, onChapter = { c -> nav.navigate(Routes.read(book, c)) })
        }
        composable(
            Routes.READ,
            listOf(
                navArgument("book") { type = NavType.StringType },
                navArgument("chapter") { type = NavType.IntType },
                navArgument("v") { type = NavType.IntType; defaultValue = 0 },
            ),
        ) { e ->
            val a = e.arguments
            ChapterScreen(
                bookId = a?.getString("book").orEmpty(),
                chapter = a?.getInt("chapter") ?: 1,
                verse = a?.getInt("v") ?: 0,
                onBack = { nav.popBackStack() },
                onChapter = { b, c -> nav.navigate(Routes.read(b, c)) { popUpTo(Routes.READ) { inclusive = true } } },
                onBookPicker = { b -> nav.navigate(Routes.chapters(b)) },
                onSermons = { b, c, v -> nav.navigate(SermonRoutes.list(b, c, v)) },
                onStudy = { v -> nav.navigate(Routes.study(a?.getString("book").orEmpty(), a?.getInt("chapter") ?: 1, v)) },
            )
        }
        composable(
            Routes.STUDY,
            listOf(
                navArgument("book") { type = NavType.StringType },
                navArgument("chapter") { type = NavType.IntType },
                navArgument("v") { type = NavType.IntType; defaultValue = 0 },
            ),
        ) { e ->
            val a = e.arguments
            PassageStudyScreen(
                bookId = a?.getString("book").orEmpty(),
                chapter = a?.getInt("chapter") ?: 1,
                verse = a?.getInt("v") ?: 0,
                onBack = { nav.popBackStack() },
                onPassage = openPassage,
                onLesson = openLesson,
            )
        }
        composable(Routes.NOTES) {
            NotesScreen(onOpen = { m ->
                when {
                    m.key.startsWith("v:") -> {
                        val parts = m.key.removePrefix("v:").split("/")
                        val book = content.book(parts.getOrNull(0).orEmpty())
                        if (book != null && parts.size == 3) openPassage(book.id, parts[1].toIntOrNull() ?: 1, parts[2].toIntOrNull() ?: 0)
                    }
                    m.key.startsWith("l:") -> openLesson(m.key.removePrefix("l:"))
                    m.key.startsWith("o:") -> openLesson(m.key.removePrefix("o:").substringBefore(":"))
                }
            }, onYourData = { nav.navigate(Routes.DATA_FROM_NOTES) })
        }
        composable(Routes.DATA_FROM_NOTES) { YourDataScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.DATA_FROM_MORE) { YourDataScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.MORE) {
            MoreScreen(
                onLanguage = { nav.navigate(Routes.LANGUAGE) },
                onDisplay = { nav.navigate(Routes.DISPLAY) },
                onDownloads = { nav.navigate(Routes.DOWNLOADS) },
                onAbout = { nav.navigate(Routes.ABOUT) },
                onLicenses = { nav.navigate(Routes.LICENSES) },
                onYourData = { nav.navigate(Routes.DATA_FROM_MORE) },
                onMcheyne = { nav.navigate(Routes.MCHEYNE) },
                onSermons = { nav.navigate(SermonRoutes.HOME) },
            )
        }
        composable(Routes.LANGUAGE) { LanguageScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.DISPLAY) { DisplayScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.DOWNLOADS) { DownloadsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.ABOUT) { AboutScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.LICENSES) { LicensesScreen(onBack = { nav.popBackStack() }) }
        // Sermons and bios (Phase 7): ui/sermons/SermonRoutes.kt.
        sermonGraph(nav, openPassage)
    }
}
