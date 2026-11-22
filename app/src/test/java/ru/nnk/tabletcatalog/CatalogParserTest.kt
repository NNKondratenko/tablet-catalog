package ru.nnk.tabletcatalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ru.nnk.tabletcatalog.content.Catalog
import ru.nnk.tabletcatalog.content.CatalogParser

class CatalogParserTest {

    private fun minimal(item: String = ITEM, extraRoot: String = "") = """
        {
          "company": { "name": "Ольхово" },
          $extraRoot
          "sections": [
            { "id": "living", "title": "Гостиная",
              "subsections": [
                { "id": "shelving", "title": "Стеллажи", "items": [ $item ] }
              ] }
          ]
        }
    """.trimIndent()

    private fun ok(text: String, exists: (String) -> Boolean = { true }): Pair<Catalog, List<String>> =
        when (val r = CatalogParser.parse(text, exists)) {
            is CatalogParser.Result.Ok -> r.catalog to r.warnings
            is CatalogParser.Result.Failed -> { fail("expected Ok, got ${r.errors}"); throw AssertionError() }
        }

    private fun errors(text: String): List<String> = when (val r = CatalogParser.parse(text)) {
        is CatalogParser.Result.Ok -> { fail("expected errors, got $r"); emptyList() }
        is CatalogParser.Result.Failed -> r.errors
    }

    @Test fun `minimal catalogue parses with defaults`() {
        val (c, warnings) = ok(minimal())
        assertEquals(emptyList<String>(), warnings)
        assertEquals("Ольхово", c.company.name)
        assertEquals(CatalogParser.DEFAULT_PIN, c.kiosk.pin)
        assertEquals(CatalogParser.DEFAULT_IDLE_SECONDS, c.kiosk.idleSeconds)
        assertEquals(0xFF2F4A3AL, c.theme.accent)
        val item = c.item("living", "shelving", "ritm")!!
        assertEquals(listOf("images/a.jpg", "images/b.jpg"), item.images)
        assertEquals(item, c.sections[0].subsections[0].items[0])
    }

    @Test fun `specs keep the order of the file`() {
        val (c, _) = ok(minimal())
        val specs = c.item("living", "shelving", "ritm")!!.specs
        assertEquals(listOf("Ширина" to "1200 мм", "Высота" to "1900 мм", "Материал" to "Дуб"), specs)
    }

    @Test fun `description splits into paragraphs on empty lines`() {
        val (c, _) = ok(minimal())
        assertEquals(listOf("Первый абзац\nпродолжение.", "Второй абзац."), c.item("living", "shelving", "ritm")!!.paragraphs)
    }

    @Test fun `cover falls back to the first picture inside`() {
        val (c, _) = ok(minimal())
        assertEquals("images/a.jpg", c.sections[0].coverOrFirst)
        assertEquals("images/a.jpg", c.sections[0].subsections[0].coverOrFirst)
    }

    @Test fun `byte order mark from Windows editors is accepted`() {
        ok("﻿" + minimal())
    }

    @Test fun `broken JSON is reported, not thrown`() {
        val e = errors("{ \"company\": { \"name\": \"Ольхово\" }, ")
        assertTrue(e.single(), e.single().startsWith("catalog.json не читается как JSON"))
    }

    @Test fun `missing fields are reported with their place in the file`() {
        val e = errors(minimal(item = """{ "id": "ritm", "images": ["images/a.jpg"] }"""))
        assertEquals(listOf("sections[0].subsections[0].items[0].title: поле обязательно"), e)
    }

    @Test fun `item without pictures is an error`() {
        val e = errors(minimal(item = """{ "id": "ritm", "title": "Ритм", "images": [] }"""))
        assertEquals(listOf("sections[0].subsections[0].items[0].images: нужен хотя бы один снимок"), e)
    }

    @Test fun `ids must be latin and unique`() {
        val bad = errors(minimal(item = """{ "id": "Ритм", "title": "Ритм", "images": ["a.jpg"] }"""))
        assertTrue(bad.toString(), bad.single().contains("items[0].id: «Ритм»"))
        val dup = errors(minimal(item = "$ITEM, $ITEM"))
        assertEquals(listOf("sections[0].subsections[0].items: id «ritm» повторяется"), dup)
    }

    @Test fun `wrong types are explained`() {
        val e = errors(minimal(item = """{ "id": "ritm", "title": 5, "images": "a.jpg", "specs": ["x"] }"""))
        assertTrue(e.toString(), e.any { it.endsWith("items[0].title: нужна строка в кавычках") })
        assertTrue(e.toString(), e.any { it.endsWith("items[0].images: нужен список путей [\"images/…jpg\"]") })
        assertTrue(e.toString(), e.any { it.endsWith("items[0].specs: нужен объект { \"Название\": \"значение\" }") })
    }

    @Test fun `empty section and catalogue are errors`() {
        val e = errors("""{ "company": { "name": "X" }, "sections": [ { "id": "a", "title": "A", "subsections": [] } ] }""")
        assertEquals(listOf("sections[0].subsections: в разделе нет подразделов"), e)
        assertEquals(listOf("sections: нет ни одного раздела"), errors("""{ "company": { "name": "X" }, "sections": [] }"""))
    }

    @Test fun `missing picture files and unknown fields are warnings`() {
        val withTypo = minimal(item = """{ "id": "ritm", "title": "Ритм", "titel": "x", "images": ["images/a.jpg", "images/gone.jpg"] }""")
        val (_, warnings) = ok(withTypo) { it != "images/gone.jpg" }
        assertEquals(
            listOf(
                "sections[0].subsections[0].items[0].titel: неизвестное поле (опечатка?) — пропущено",
                "sections[0].subsections[0].items[0].images[1]: нет файла images/gone.jpg",
            ),
            warnings,
        )
    }

    @Test fun `kiosk and theme settings are validated`() {
        val (c, _) = ok(minimal(extraRoot = """ "kiosk": { "pin": "2468", "idleSeconds": 45 }, "theme": { "accent": "#8a5a2b" }, """))
        assertEquals("2468", c.kiosk.pin)
        assertEquals(45, c.kiosk.idleSeconds)
        assertEquals(0xFF8A5A2BL, c.theme.accent)

        val e = errors(minimal(extraRoot = """ "kiosk": { "pin": "12", "idleSeconds": 5 }, "theme": { "accent": "green" }, """))
        assertEquals(
            listOf(
                "theme.accent: цвет в виде #RRGGBB",
                "kiosk.pin: PIN — от 4 до 8 цифр",
                "kiosk.idleSeconds: от 15 до 3600 секунд",
            ),
            e,
        )
    }

    private companion object {
        const val ITEM = """
            { "id": "ritm", "title": "Стеллаж «Ритм»", "price": "от 74 900 ₽",
              "images": ["images/a.jpg", "images/b.jpg"],
              "description": "Первый абзац\nпродолжение.\n\n  Второй абзац.  ",
              "specs": { "Ширина": "1200 мм", "Высота": "1900 мм", "Материал": "Дуб" } }
        """
    }
}
