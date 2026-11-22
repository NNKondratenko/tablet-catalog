package ru.nnk.tabletcatalog.ui

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import ru.nnk.tabletcatalog.R
import ru.nnk.tabletcatalog.content.ContentSource

/** A catalogue picture; a missing file leaves a calm placeholder instead of a hole. */
@Composable
fun Picture(
    path: String?,
    state: ContentSource.State.Ready,
    source: ContentSource,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    description: String? = null,
    background: Color = Tile,
) {
    Box(modifier.background(background)) {
        if (path != null) {
            AsyncImage(
                model = source.image(state, path),
                contentDescription = description,
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/** The company mark: the logo from catalog.json, or the leaf of the launcher icon. */
@Composable
fun Logo(state: ContentSource.State.Ready, source: ContentSource, size: Dp) {
    val logo = state.catalog.company.logo
    if (logo != null) {
        Picture(logo, state, source, Modifier.size(size), ContentScale.Fit)
    } else {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(size * 1.5f))
        }
    }
}

/**
 * Fires after the finger stays down for [millis]. The service menu hides behind a long hold
 * on the logo: visitors don't find it, staff do.
 */
fun Modifier.holdFor(millis: Long, onHold: () -> Unit): Modifier = this.then(
    Modifier.pointerInput(millis) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var released = false
            withTimeoutOrNull(millis) {
                waitForUpOrCancellation()
                released = true
            }
            if (!released) {
                onHold()
                // Swallow the rest of this touch so it does not also tap whatever is underneath.
                do {
                    val e = awaitPointerEvent()
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
            }
        }
    },
)

/** The time of the last touch, read by the kiosk idle timer. */
val LocalLastTouch = staticCompositionLocalOf<MutableLongState?> { null }

/**
 * Dialogs are windows of their own: their touches do not pass through the activity, so
 * each dialog root reports them here, or the idle timer would close a photo being looked at.
 */
fun Modifier.reportTouches(state: MutableLongState?): Modifier = this.then(
    Modifier.pointerInput(state) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                state?.longValue = SystemClock.uptimeMillis()
            }
        }
    },
)
