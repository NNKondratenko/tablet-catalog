@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package ru.nnk.tabletcatalog.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import ru.nnk.tabletcatalog.content.ContentSource
import ru.nnk.tabletcatalog.content.Item

/** Swipeable photos of an item with thumbnails; a tap opens them full screen. */
@Composable
fun Gallery(item: Item, state: ContentSource.State.Ready, source: ContentSource, modifier: Modifier) {
    val pager = rememberPagerState { item.images.size }
    var fullscreen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val wide = LocalWide.current
    Column(modifier) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(if (wide) 14.dp else 0.dp))
                .background(Tile),
        ) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize().testTag("gallery")) { page ->
                Picture(
                    item.images[page],
                    state,
                    source,
                    Modifier.fillMaxSize().clickable { fullscreen = true },
                    description = "${item.title}, фото ${page + 1}",
                )
            }
            if (item.images.size > 1) {
                Dots(pager, Modifier.align(Alignment.BottomCenter).padding(12.dp))
            }
        }
        if (item.images.size > 1) {
            LazyRow(
                Modifier.fillMaxWidth().padding(top = 12.dp, start = if (wide) 0.dp else 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(item.images) { i, path ->
                    val selected = pager.currentPage == i
                    Picture(
                        path,
                        state,
                        source,
                        Modifier
                            .height(if (wide) 84.dp else 64.dp)
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(8.dp))
                            .border(
                                BorderStroke(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                RoundedCornerShape(8.dp),
                            )
                            .clickable { scope.launch { pager.animateScrollToPage(i) } },
                    )
                }
            }
        }
    }
    if (fullscreen) {
        FullscreenGallery(item, state, source, pager.currentPage) { page ->
            fullscreen = false
            scope.launch { pager.scrollToPage(page) }
        }
    }
}

@Composable
private fun Dots(pager: PagerState, modifier: Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x66000000))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(pager.pageCount) { i ->
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (i == pager.currentPage) Color.White else Color.White.copy(alpha = 0.45f)),
            )
        }
    }
}

@Composable
private fun FullscreenGallery(item: Item, state: ContentSource.State.Ready, source: ContentSource, start: Int, onClose: (Int) -> Unit) {
    val pager = rememberPagerState(initialPage = start) { item.images.size }
    Dialog(
        onDismissRequest = { onClose(pager.currentPage) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF111311))
                .reportTouches(LocalLastTouch.current)
                .semantics { testTagsAsResourceId = true }
                .testTag("fullscreen"),
        ) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                Box(Modifier.fillMaxSize().background(Color(0xFF111311))) {
                    Picture(
                        item.images[page],
                        state,
                        source,
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                        background = Color.Transparent,
                        description = "${item.title}, фото ${page + 1}",
                    )
                }
            }
            Text(
                "${pager.currentPage + 1} / ${item.images.size}",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.TopStart).padding(24.dp),
            )
            IconButton(
                onClick = { onClose(pager.currentPage) },
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).testTag("close"),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Закрыть", tint = Color.White)
            }
        }
    }
}
