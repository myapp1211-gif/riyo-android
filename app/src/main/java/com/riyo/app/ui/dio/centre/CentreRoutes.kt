package com.riyo.app.ui.dio.centre

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.riyo.app.domain.engine.CentreFilter
import com.riyo.app.domain.model.Category
import com.riyo.app.ui.Nav

/**
 * DIO CENTRE routes (DIO-owned notification surface; task DIO-RC-UX-001; presented to users as the DIO Centre since DIO V2, never as
 * "Riyo Centre"). Routes.CENTRE ("centre", used by the Riyo glyph on every tab, Riyo's own relay notification and old deep links) renders the SAME [CentreHome]: one Centre, no copy.
 */
object CentreRoutes {
    const val HOME = "dio/centre"
    const val HOME_PATTERN = "dio/centre?filter={filter}"
    const val APP_PATTERN = "dio/centre/app/{pkg}?category={category}&filter={filter}"
    const val CATEGORIES = "dio/centre/categories"
    const val CATEGORY_PATTERN = "dio/centre/cat/{name}?filter={filter}"
    const val DASHBOARD = "dio/centre/dashboard"
    const val SEARCH = "dio/centre/search"
    const val SUGGESTIONS = "dio/centre/suggestions"
    const val MORE = "dio/centre/more"
    /** DIO V2: the view of one chat app (WhatsApp, Telegram, ...): where Riyo's own rules for it live. */
    const val CHAT_PATTERN = "dio/centre/chat/{pkg}"
    fun chat(pkg: String) = "dio/centre/chat/" + android.net.Uri.encode(pkg)

    const val ARG_PKG = "pkg"
    const val ARG_CATEGORY = "category"
    const val ARG_FILTER = "filter"
    const val ARG_NAME = "name"

    /** The Centre home, optionally showing only the apps with unseen or awareness items. */
    fun home(filter: CentreFilter = CentreFilter.ALL) = if (filter == CentreFilter.ALL) HOME else "$HOME?filter=${filter.name}"

    /** One app's page, optionally limited to one category (reached through a category) and a filter. */
    fun app(pkg: String, category: Category? = null, filter: CentreFilter = CentreFilter.ALL): String {
        val q = listOfNotNull(category?.let { "category=${it.name}" }, filter.takeIf { it != CentreFilter.ALL }?.let { "filter=${it.name}" })
        return "dio/centre/app/" + android.net.Uri.encode(pkg) + if (q.isEmpty()) "" else "?" + q.joinToString("&")
    }

    /** One category: its apps. */
    fun category(c: Category, filter: CentreFilter = CentreFilter.ALL) = "dio/centre/cat/${c.name}" + if (filter == CentreFilter.ALL) "" else "?filter=${filter.name}"
}

internal fun parseFilter(name: String?): CentreFilter = CentreFilter.entries.firstOrNull { it.name == name } ?: CentreFilter.ALL
internal fun parseCategory(name: String?): Category? = Category.entries.firstOrNull { it.name == name }

/** Registered once from DioNavGraph. */
fun NavGraphBuilder.dioCentreRoutes(nav: Nav) {
    composable(CentreRoutes.HOME_PATTERN, arguments = listOf(navArgument(CentreRoutes.ARG_FILTER) { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
        CentreHome(nav, initialFilter = parseFilter(e.arguments?.getString(CentreRoutes.ARG_FILTER)))
    }
    composable(CentreRoutes.APP_PATTERN, arguments = listOf(
        navArgument(CentreRoutes.ARG_PKG) { type = NavType.StringType },
        navArgument(CentreRoutes.ARG_CATEGORY) { type = NavType.StringType; nullable = true; defaultValue = null },
        navArgument(CentreRoutes.ARG_FILTER) { type = NavType.StringType; nullable = true; defaultValue = null },
    )) { e ->
        CentreAppPage(
            pkg = e.arguments?.getString(CentreRoutes.ARG_PKG).orEmpty(), category = parseCategory(e.arguments?.getString(CentreRoutes.ARG_CATEGORY)),
            initialFilter = parseFilter(e.arguments?.getString(CentreRoutes.ARG_FILTER)), nav = nav,
        )
    }
    composable(CentreRoutes.CATEGORIES) { CentreCategoriesScreen(nav) }
    composable(CentreRoutes.CATEGORY_PATTERN, arguments = listOf(
        navArgument(CentreRoutes.ARG_NAME) { type = NavType.StringType },
        navArgument(CentreRoutes.ARG_FILTER) { type = NavType.StringType; nullable = true; defaultValue = null },
    )) { e ->
        CentreCategoryAppsScreen(parseCategory(e.arguments?.getString(CentreRoutes.ARG_NAME)), parseFilter(e.arguments?.getString(CentreRoutes.ARG_FILTER)), nav)
    }
    composable(CentreRoutes.DASHBOARD) { CentreDashboardScreen(nav) }
    composable(CentreRoutes.SEARCH) { CentreSearchScreen(nav) }
    composable(CentreRoutes.SUGGESTIONS) { CentreSuggestionsScreen(nav) }
    composable(CentreRoutes.MORE) { CentreMoreScreen(nav) }
    composable(CentreRoutes.CHAT_PATTERN, arguments = listOf(navArgument(CentreRoutes.ARG_PKG) { type = NavType.StringType })) { e ->
        CommunicationAppScreen(e.arguments?.getString(CentreRoutes.ARG_PKG).orEmpty(), nav)
    }
}
