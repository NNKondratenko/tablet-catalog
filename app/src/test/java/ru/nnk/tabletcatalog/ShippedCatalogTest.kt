package ru.nnk.tabletcatalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ru.nnk.tabletcatalog.content.Catalog
import ru.nnk.tabletcatalog.content.CatalogParser
import java.io.File

/**
 * The content that ships in the APK. Whoever edits catalog.json on GitHub gets a red build
 * with the exact problem instead of a broken showroom.
 */
class ShippedCatalogTest {

    // Gradle runs unit tests with the module directory as the working directory.
    private val root = File("src/main/assets/catalog")

    private fun load(): Pair<Catalog, List<String>> {
        val text = File(root, "catalog.json").readText()
        return when (val r = CatalogParser.parse(text) { File(root, it).isFile }) {
            is CatalogParser.Result.Ok -> r.catalog to r.warnings
            is CatalogParser.Result.Failed -> { fail("catalog.json:\n" + r.errors.joinToString("\n")); throw AssertionError() }
        }
    }

    @Test fun `catalog json is valid and every picture is in place`() {
        val (_, warnings) = load()
        assertEquals("catalog.json warnings", emptyList<String>(), warnings)
    }

    @Test fun `every section, subsection and item is filled in`() {
        val (c, _) = load()
        for (s in c.sections) {
            assertTrue("${s.id}: cover", s.coverOrFirst != null)
            for (sub in s.subsections) for (item in sub.items) {
                assertTrue("${item.id}: description", item.paragraphs.isNotEmpty())
                assertTrue("${item.id}: specs", item.specs.isNotEmpty())
            }
        }
    }

    @Test fun `no picture in the folder is left unused`() {
        val (c, _) = load()
        val used = c.imagePaths().toSet()
        val files = File(root, "images").listFiles().orEmpty().map { "images/${it.name}" }.toSet()
        assertEquals("pictures not referenced from catalog.json (they only make the APK bigger)", emptySet<String>(), files - used)
    }
}
