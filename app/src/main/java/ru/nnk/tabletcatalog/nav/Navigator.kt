package ru.nnk.tabletcatalog.nav

import ru.nnk.tabletcatalog.content.Catalog

/** Where the visitor is. Ids, not objects: a route survives a content reload. */
sealed interface Route {
    data object Home : Route
    data class Section(val sectionId: String) : Route
    data class Subsection(val sectionId: String, val subsectionId: String) : Route
    data class Item(val sectionId: String, val subsectionId: String, val itemId: String) : Route
}

data class Crumb(val title: String, val route: Route)

/**
 * The back stack of the catalogue. Plain Kotlin so it is unit-tested; the Compose layer
 * observes [stack] through a snapshot state wrapper.
 *
 * The stack always mirrors the hierarchy (home → section → subsection → item), whatever
 * path led there: opening an item from anywhere puts its section and subsection under it,
 * so «Назад» and the breadcrumbs always agree.
 */
class Navigator(initial: List<Route> = listOf(Route.Home)) {

    var stack: List<Route> = initial.ifEmpty { listOf(Route.Home) }
        private set

    val current: Route get() = stack.last()
    val atHome: Boolean get() = stack.size == 1

    fun open(route: Route) {
        stack = pathTo(route)
    }

    /** @return false when already at home (nothing to go back to). */
    fun back(): Boolean {
        if (atHome) return false
        stack = stack.dropLast(1)
        return true
    }

    fun home() {
        stack = listOf(Route.Home)
    }

    /**
     * After the content was reloaded: keep the deepest part of the path that still exists,
     * so an editor checking a fix on the tablet stays where they were.
     */
    fun revalidate(catalog: Catalog) {
        stack = stack.takeWhile { exists(catalog, it) }.ifEmpty { listOf(Route.Home) }
    }

    fun crumbs(catalog: Catalog): List<Crumb> = stack.mapNotNull { r -> title(catalog, r)?.let { Crumb(it, r) } }

    companion object {
        fun pathTo(route: Route): List<Route> = when (route) {
            Route.Home -> listOf(Route.Home)
            is Route.Section -> listOf(Route.Home, route)
            is Route.Subsection -> listOf(Route.Home, Route.Section(route.sectionId), route)
            is Route.Item -> listOf(
                Route.Home,
                Route.Section(route.sectionId),
                Route.Subsection(route.sectionId, route.subsectionId),
                route,
            )
        }

        fun exists(catalog: Catalog, route: Route): Boolean = title(catalog, route) != null

        fun title(catalog: Catalog, route: Route): String? = when (route) {
            Route.Home -> catalog.company.name
            is Route.Section -> catalog.section(route.sectionId)?.title
            is Route.Subsection -> catalog.subsection(route.sectionId, route.subsectionId)?.title
            is Route.Item -> catalog.item(route.sectionId, route.subsectionId, route.itemId)?.title
        }

        /** Neighbours inside a subsection, for the «previous / next» arrows on an item card. */
        fun siblings(catalog: Catalog, route: Route.Item): Pair<Route.Item?, Route.Item?> {
            val items = catalog.subsection(route.sectionId, route.subsectionId)?.items ?: return null to null
            val i = items.indexOfFirst { it.id == route.itemId }
            if (i < 0) return null to null
            fun at(j: Int) = items.getOrNull(j)?.let { Route.Item(route.sectionId, route.subsectionId, it.id) }
            return at(i - 1) to at(i + 1)
        }
    }
}
