package com.readinghisword.app.ui.sermons

import android.net.Uri
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument

/**
 * The sermon screens' routes. Lists and the reader sit under `bible/` (the Bible tab, where "Sermons" on a verse opens
 * them); the Sermons home and downloads under `more/` (More › Sermons).
 */
object SermonRoutes {
    const val HOME = "more/sermons"
    const val PACKS = "more/sermons/packs"
    private const val BOOK = "more/sermons/book/{book}"
    private const val LIST = "bible/sermons/{book}/{chapter}?v={v}"
    private const val READ = "bible/sermon/{id}?book={book}&c={c}&lang={lang}"
    private const val BIO = "bible/bio/{kind}/{id}?lang={lang}"

    fun book(book: String) = "more/sermons/book/${Uri.encode(book)}"
    fun list(book: String, chapter: Int, verse: Int = 0) = "bible/sermons/${Uri.encode(book)}/$chapter?v=$verse"
    fun read(id: String, book: String?, chapter: Int, lang: String?) =
        "bible/sermon/${Uri.encode(id)}?book=${Uri.encode(book.orEmpty())}&c=$chapter&lang=${Uri.encode(lang.orEmpty())}"
    fun bio(kind: String, id: String, lang: String?) = "bible/bio/$kind/${Uri.encode(id)}?lang=${Uri.encode(lang.orEmpty())}"

    /** Adds the sermon screens to the app's graph. [openPassage] opens the Bible at a book id, chapter and verse. */
    fun NavGraphBuilder.sermonGraph(nav: NavHostController, openPassage: (String, Int, Int) -> Unit) {
        val sermonNav = SermonNav(
            passage = openPassage,
            sermon = { id, book, c, lang -> nav.navigate(read(id, book, c, lang)) },
            bio = { kind, id, lang -> nav.navigate(bio(kind, id, lang)) },
        )
        val str = { name: String -> navArgument(name) { type = NavType.StringType; defaultValue = "" } }
        composable(HOME) {
            SermonsHomeScreen(
                onBack = { nav.popBackStack() },
                onBook = { nav.navigate(book(it)) },
                onPacks = { nav.navigate(PACKS) },
                nav = sermonNav,
            )
        }
        composable(PACKS) { SermonPacksScreen(onBack = { nav.popBackStack() }) }
        composable(BOOK, listOf(str("book"))) { e ->
            val b = e.arguments?.getString("book").orEmpty()
            SermonBookScreen(b, onBack = { nav.popBackStack() }, onChapter = { c -> nav.navigate(list(b, c)) })
        }
        composable(LIST, listOf(str("book"), navArgument("chapter") { type = NavType.IntType }, navArgument("v") { type = NavType.IntType; defaultValue = 0 })) { e ->
            val a = e.arguments
            SermonListScreen(a?.getString("book").orEmpty(), a?.getInt("chapter") ?: 1, a?.getInt("v") ?: 0, onBack = { nav.popBackStack() }, nav = sermonNav)
        }
        composable(READ, listOf(str("id"), str("book"), navArgument("c") { type = NavType.IntType; defaultValue = 0 }, str("lang"))) { e ->
            val a = e.arguments
            SermonReaderScreen(
                id = a?.getString("id").orEmpty(),
                bookId = a?.getString("book")?.takeIf { it.isNotEmpty() },
                chapter = a?.getInt("c") ?: 0,
                lang = a?.getString("lang")?.takeIf { it.isNotEmpty() },
                onBack = { nav.popBackStack() },
                nav = sermonNav,
            )
        }
        composable(BIO, listOf(str("kind"), str("id"), str("lang"))) { e ->
            val a = e.arguments
            BioScreen(
                kind = a?.getString("kind").orEmpty(),
                id = a?.getString("id").orEmpty(),
                lang = a?.getString("lang")?.takeIf { it.isNotEmpty() },
                onBack = { nav.popBackStack() },
                nav = sermonNav,
            )
        }
    }
}
