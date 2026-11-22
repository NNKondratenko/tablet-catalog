package ru.nnk.tabletcatalog.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.nnk.tabletcatalog.content.ContentSource
import ru.nnk.tabletcatalog.content.Item
import ru.nnk.tabletcatalog.content.Section
import ru.nnk.tabletcatalog.content.Subsection
import ru.nnk.tabletcatalog.content.plural
import ru.nnk.tabletcatalog.nav.Navigator
import ru.nnk.tabletcatalog.nav.Route

private val CardShape = RoundedCornerShape(14.dp)

@Composable
private fun gutter() = if (LocalWide.current) 32.dp else 16.dp

// --- top bar -------------------------------------------------------------------------------

@Composable
fun TopBar(state: ContentSource.State.Ready, source: ContentSource, nav: NavState, onHold: () -> Unit) {
    val wide = LocalWide.current
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .height(if (wide) 72.dp else 60.dp)
                .padding(horizontal = if (wide) 20.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!nav.atHome) {
                IconButton(onClick = { nav.back() }, modifier = Modifier.testTag("back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            // The logo: a tap goes home, a 3-second hold opens the PIN prompt of the service menu.
            Row(
                Modifier
                    .testTag("logo")
                    .clip(RoundedCornerShape(24.dp))
                    .holdFor(3_000, onHold)
                    .clickable { nav.home() }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Logo(state, source, if (wide) 40.dp else 34.dp)
                Text(
                    state.catalog.company.name,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 12.dp),
                    maxLines = 1,
                )
            }
            if (wide && !nav.atHome) {
                Breadcrumbs(state, nav, Modifier.weight(1f).padding(start = 24.dp))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun Breadcrumbs(state: ContentSource.State.Ready, nav: NavState, modifier: Modifier) {
    val crumbs = nav.crumbs(state).drop(1)
    Row(modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        crumbs.forEachIndexed { i, crumb ->
            val last = i == crumbs.lastIndex
            if (i > 0) Text("/", color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 8.dp))
            Text(
                crumb.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (last) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = if (last) Modifier else Modifier.clip(RoundedCornerShape(6.dp)).clickable { nav.open(crumb.route) }.padding(4.dp),
            )
        }
    }
}

// --- home ----------------------------------------------------------------------------------

@Composable
fun HomeScreen(state: ContentSource.State.Ready, source: ContentSource, nav: NavState) {
    val wide = LocalWide.current
    val company = state.catalog.company
    val sections = state.catalog.sections
    val g = gutter()
    // A showroom tablet shows every section at once, no scrolling: up to 6 tiles fill the screen.
    if (wide && sections.size <= 6) {
        val columns = if (sections.size <= 4) 2 else 3
        Column(Modifier.fillMaxSize().padding(g), verticalArrangement = Arrangement.spacedBy(g)) {
            company.tagline?.let { Tagline(it) }
            sections.chunked(columns).forEach { row ->
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(g)) {
                    row.forEach { section ->
                        SectionTile(section, state, source, Modifier.weight(1f).fillMaxHeight()) {
                            nav.open(Route.Section(section.id))
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            company.footer?.let { Footer(it) }
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (wide) 3 else 1),
        contentPadding = PaddingValues(g),
        horizontalArrangement = Arrangement.spacedBy(g),
        verticalArrangement = Arrangement.spacedBy(g),
        modifier = Modifier.fillMaxSize(),
    ) {
        company.tagline?.let { item(span = { GridItemSpan(maxLineSpan) }) { Tagline(it) } }
        items(sections, key = { it.id }) { section ->
            SectionTile(section, state, source, Modifier.fillMaxWidth().aspectRatio(if (wide) 1.6f else 1.5f)) {
                nav.open(Route.Section(section.id))
            }
        }
        company.footer?.let { item(span = { GridItemSpan(maxLineSpan) }) { Footer(it) } }
    }
}

@Composable
private fun Tagline(text: String) {
    Text(
        text,
        style = if (LocalWide.current) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
        modifier = Modifier.widthIn(max = 900.dp),
    )
}

@Composable
private fun Footer(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SectionTile(section: Section, state: ContentSource.State.Ready, source: ContentSource, modifier: Modifier, onClick: () -> Unit) {
    val wide = LocalWide.current
    Box(
        modifier
            .clip(CardShape)
            .clickable(onClick = onClick),
    ) {
        Picture(section.coverOrFirst, state, source, Modifier.matchParentSize())
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xB3141814))),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(if (wide) 24.dp else 16.dp)) {
            Text(section.title, style = MaterialTheme.typography.headlineSmall, color = Color.White)
            Text(
                section.description ?: section.subsections.joinToString(" · ") { it.title },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

// --- section -------------------------------------------------------------------------------

@Composable
fun SectionScreen(section: Section, state: ContentSource.State.Ready, source: ContentSource, nav: NavState) {
    val g = gutter()
    LazyVerticalGrid(
        // A tablet section has few subsections: 2–3 large tiles across instead of a sparse grid.
        columns = if (LocalWide.current) GridCells.Fixed(section.subsections.size.coerceIn(2, 3)) else GridCells.Adaptive(260.dp),
        contentPadding = PaddingValues(g),
        horizontalArrangement = Arrangement.spacedBy(g),
        verticalArrangement = Arrangement.spacedBy(g),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Heading(section.title, section.description) }
        items(section.subsections, key = { it.id }) { sub ->
            Tile(
                title = sub.title,
                caption = plural(sub.items.size, "модель", "модели", "моделей"),
                picture = sub.coverOrFirst,
                state = state,
                source = source,
                // Two or three tiles across a tablet: a wider picture keeps the captions on screen.
                pictureRatio = if (LocalWide.current) 16f / 9f else 4f / 3f,
            ) { nav.open(Route.Subsection(section.id, sub.id)) }
        }
    }
}

// --- subsection ----------------------------------------------------------------------------

@Composable
fun SubsectionScreen(sectionId: String, sub: Subsection, state: ContentSource.State.Ready, source: ContentSource, nav: NavState) {
    val g = gutter()
    LazyVerticalGrid(
        columns = if (LocalWide.current) GridCells.Fixed(sub.items.size.coerceIn(3, 4)) else GridCells.Adaptive(240.dp),
        contentPadding = PaddingValues(g),
        horizontalArrangement = Arrangement.spacedBy(g),
        verticalArrangement = Arrangement.spacedBy(g),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Heading(sub.title, sub.description) }
        items(sub.items, key = { it.id }) { item ->
            Tile(
                title = item.title,
                caption = item.subtitle,
                price = item.price,
                picture = item.images.firstOrNull(),
                state = state,
                source = source,
            ) { nav.open(Route.Item(sectionId, sub.id, item.id)) }
        }
    }
}

@Composable
private fun Heading(title: String, description: String?) {
    Column(Modifier.padding(bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.displaySmall)
        if (description != null) {
            Text(
                description,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(max = 820.dp).padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Tile(
    title: String,
    caption: String?,
    picture: String?,
    state: ContentSource.State.Ready,
    source: ContentSource,
    price: String? = null,
    pictureRatio: Float = 4f / 3f,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column {
            Picture(picture, state, source, Modifier.fillMaxWidth().aspectRatio(pictureRatio))
            Column(Modifier.padding(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (caption != null) {
                    Text(
                        caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (price != null) {
                    Text(
                        price,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

// --- item card -----------------------------------------------------------------------------

@Composable
fun ItemScreen(route: Route.Item, item: Item, state: ContentSource.State.Ready, source: ContentSource, nav: NavState) {
    val wide = LocalWide.current
    val (prev, next) = Navigator.siblings(state.catalog, route)
    val g = gutter()
    if (wide) {
        Row(Modifier.fillMaxSize().padding(g), horizontalArrangement = Arrangement.spacedBy(g)) {
            Gallery(item, state, source, Modifier.weight(1.45f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                ItemText(item)
                Siblings(state, prev, next, nav)
            }
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Gallery(item, state, source, Modifier.fillMaxWidth().aspectRatio(4f / 3.4f))
            Column(Modifier.padding(g)) {
                ItemText(item)
                Siblings(state, prev, next, nav)
            }
        }
    }
}

@Composable
private fun ItemText(item: Item) {
    Text(item.title, style = MaterialTheme.typography.displaySmall)
    item.subtitle?.let {
        Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
    item.price?.let {
        Text(it, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
    }
    item.paragraphs.forEach {
        Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 14.dp))
    }
    if (item.specs.isNotEmpty()) {
        Text("Характеристики", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
        item.specs.forEach { (name, value) ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1.3f))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun Siblings(state: ContentSource.State.Ready, prev: Route.Item?, next: Route.Item?, nav: NavState) {
    if (prev == null && next == null) return
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (prev != null) {
            OutlinedButton(onClick = { nav.open(prev) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(Navigator.title(state.catalog, prev).orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (next != null) {
            OutlinedButton(onClick = { nav.open(next) }, modifier = Modifier.weight(1f)) {
                Text(Navigator.title(state.catalog, next).orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}
