package ru.nnk.tabletcatalog.content

/**
 * The catalogue as the content editor wrote it in catalog.json:
 * sections → subsections → items. Image fields are paths relative to the catalog folder
 * (`images/table-1.jpg`), resolved by [ContentSource].
 */
data class Catalog(
    val company: Company,
    val theme: ThemeColors,
    val kiosk: KioskDefaults,
    val sections: List<Section>,
) {
    fun section(id: String): Section? = sections.firstOrNull { it.id == id }

    fun subsection(sectionId: String, id: String): Subsection? =
        section(sectionId)?.subsections?.firstOrNull { it.id == id }

    fun item(sectionId: String, subsectionId: String, id: String): Item? =
        subsection(sectionId, subsectionId)?.items?.firstOrNull { it.id == id }

    /** Every image path the catalogue refers to, for checks. */
    fun imagePaths(): List<String> = buildList {
        company.logo?.let(::add)
        for (s in sections) {
            s.cover?.let(::add)
            for (sub in s.subsections) {
                sub.cover?.let(::add)
                for (item in sub.items) addAll(item.images)
            }
        }
    }
}

data class Company(
    val name: String,
    val tagline: String?,
    val logo: String?,
    /** A line at the bottom of the home screen: address of the showroom, hours, a phone. */
    val footer: String?,
)

/** Colours as 0xAARRGGBB. */
data class ThemeColors(
    val accent: Long,
    val background: Long,
)

data class KioskDefaults(
    /** PIN to open the service menu until it is changed on the tablet. */
    val pin: String,
    /** Back to the home screen after this many seconds without a touch (kiosk mode). */
    val idleSeconds: Int,
)

data class Section(
    val id: String,
    val title: String,
    val description: String?,
    val cover: String?,
    val subsections: List<Subsection>,
) {
    /** The picture of the tile: its own cover, else the first picture inside. */
    val coverOrFirst: String? get() = cover ?: subsections.firstNotNullOfOrNull { it.coverOrFirst }
}

data class Subsection(
    val id: String,
    val title: String,
    val description: String?,
    val cover: String?,
    val items: List<Item>,
) {
    val coverOrFirst: String? get() = cover ?: items.firstNotNullOfOrNull { it.images.firstOrNull() }
}

data class Item(
    val id: String,
    val title: String,
    val subtitle: String?,
    val price: String?,
    val images: List<String>,
    /** Plain text; an empty line starts a new paragraph. */
    val description: String,
    /** Name → value, in the order of the file. */
    val specs: List<Pair<String, String>>,
) {
    val paragraphs: List<String>
        get() = description.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
}
