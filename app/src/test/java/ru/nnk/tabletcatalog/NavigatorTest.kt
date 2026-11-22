package ru.nnk.tabletcatalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.nnk.tabletcatalog.content.Catalog
import ru.nnk.tabletcatalog.content.CatalogParser
import ru.nnk.tabletcatalog.nav.Navigator
import ru.nnk.tabletcatalog.nav.Route

class NavigatorTest {

    private fun catalog(items: String = """ "a", "b", "c" """): Catalog {
        val list = items.split(",").map { it.trim().trim('"') }.joinToString(",") {
            """{ "id": "$it", "title": "Позиция ${it.uppercase()}", "images": ["$it.jpg"] }"""
        }
        val text = """
            { "company": { "name": "Ольхово" },
              "sections": [
                { "id": "dining", "title": "Столовая", "subsections": [
                  { "id": "tables", "title": "Столы", "items": [ $list ] },
                  { "id": "chairs", "title": "Стулья", "items": [ { "id": "s", "title": "Стул", "images": ["s.jpg"] } ] }
                ] }
              ] }
        """
        return (CatalogParser.parse(text) as CatalogParser.Result.Ok).catalog
    }

    private val item = Route.Item("dining", "tables", "b")

    @Test fun `starts at home and cannot go back from there`() {
        val nav = Navigator()
        assertEquals(Route.Home, nav.current)
        assertTrue(nav.atHome)
        assertFalse(nav.back())
        assertEquals(listOf(Route.Home), nav.stack)
    }

    @Test fun `walking down the hierarchy and back`() {
        val nav = Navigator()
        nav.open(Route.Section("dining"))
        nav.open(Route.Subsection("dining", "tables"))
        nav.open(item)
        assertEquals(4, nav.stack.size)
        assertTrue(nav.back())
        assertEquals(Route.Subsection("dining", "tables"), nav.current)
        assertTrue(nav.back())
        assertTrue(nav.back())
        assertTrue(nav.atHome)
    }

    @Test fun `an item opened directly still has its section and subsection underneath`() {
        val nav = Navigator()
        nav.open(item)
        assertEquals(
            listOf(Route.Home, Route.Section("dining"), Route.Subsection("dining", "tables"), item),
            nav.stack,
        )
    }

    @Test fun `moving to the next item replaces the card instead of piling up`() {
        val nav = Navigator()
        nav.open(item)
        nav.open(Route.Item("dining", "tables", "c"))
        nav.back()
        assertEquals(Route.Subsection("dining", "tables"), nav.current)
    }

    @Test fun `home clears the stack`() {
        val nav = Navigator()
        nav.open(item)
        nav.home()
        assertEquals(listOf(Route.Home), nav.stack)
    }

    @Test fun `breadcrumbs follow the stack with titles`() {
        val nav = Navigator()
        nav.open(item)
        assertEquals(listOf("Ольхово", "Столовая", "Столы", "Позиция B"), nav.crumbs(catalog()).map { it.title })
    }

    @Test fun `after a content reload the deepest surviving screen stays open`() {
        val nav = Navigator()
        nav.open(item)
        nav.revalidate(catalog(items = """ "a", "c" """))
        assertEquals(Route.Subsection("dining", "tables"), nav.current)

        nav.revalidate(catalog())
        assertEquals(Route.Subsection("dining", "tables"), nav.current)
    }

    @Test fun `siblings inside a subsection`() {
        val c = catalog()
        assertEquals(Route.Item("dining", "tables", "a") to Route.Item("dining", "tables", "c"), Navigator.siblings(c, item))
        assertEquals(null to Route.Item("dining", "tables", "b"), Navigator.siblings(c, Route.Item("dining", "tables", "a")))
        assertEquals(null to null, Navigator.siblings(c, Route.Item("dining", "chairs", "s")))
        assertEquals(null to null, Navigator.siblings(c, Route.Item("dining", "tables", "gone")))
    }
}
