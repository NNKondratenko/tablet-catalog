package ru.nnk.tabletcatalog.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.nnk.tabletcatalog.content.ContentSource
import ru.nnk.tabletcatalog.kiosk.KioskController
import ru.nnk.tabletcatalog.kiosk.KioskRules
import ru.nnk.tabletcatalog.kiosk.PinGate
import ru.nnk.tabletcatalog.nav.Crumb
import ru.nnk.tabletcatalog.nav.Navigator
import ru.nnk.tabletcatalog.nav.Route

/** Compose-observable wrapper of [Navigator]. */
class NavState {
    private val navigator = Navigator()
    var stack by mutableStateOf(navigator.stack)
        private set
    val current: Route get() = stack.last()
    val atHome: Boolean get() = stack.size == 1

    fun open(route: Route) = sync { navigator.open(route) }
    fun back() = sync { navigator.back() }
    fun home() = sync { navigator.home() }
    fun revalidate(state: ContentSource.State.Ready) = sync { navigator.revalidate(state.catalog) }
    // Reads [stack], the snapshot state, so the breadcrumbs recompose on every move.
    fun crumbs(state: ContentSource.State.Ready): List<Crumb> =
        stack.mapNotNull { r -> Navigator.title(state.catalog, r)?.let { Crumb(it, r) } }

    private fun sync(block: () -> Unit) {
        block()
        stack = navigator.stack
    }
}

private enum class Overlay { None, Pin, Service }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CatalogApp(source: ContentSource, kiosk: KioskController, lastTouch: MutableLongState) {
    var state by remember { mutableStateOf<ContentSource.State>(ContentSource.State.Loading) }
    val nav = remember { NavState() }
    var overlay by remember { mutableStateOf(Overlay.None) }
    // Survives closing the prompt: guessing is limited across attempts, not per dialog.
    val pinGate = remember { PinGate({ SystemClock.elapsedRealtime() }) }
    val scope = rememberCoroutineScope()

    fun reload() {
        scope.launch {
            val next = withContext(Dispatchers.IO) { source.load() }
            state = next
            if (next is ContentSource.State.Ready) nav.revalidate(next)
        }
    }
    LaunchedEffect(Unit) { reload() }

    val ready = state as? ContentSource.State.Ready
    val idleSeconds = kiosk.idleOverride ?: ready?.catalog?.kiosk?.idleSeconds ?: 120
    val pin = kiosk.pinOverride ?: ready?.catalog?.kiosk?.pin ?: "1234"

    // Back to the start after a pause, so the next visitor finds the catalogue at its first page.
    LaunchedEffect(kiosk.enabled, idleSeconds) {
        if (!kiosk.enabled) return@LaunchedEffect
        while (true) {
            delay(1_000)
            val nothingToReset = nav.atHome && overlay == Overlay.None
            if (KioskRules.idleExpired(SystemClock.uptimeMillis(), lastTouch.longValue, idleSeconds, nothingToReset)) {
                overlay = Overlay.None
                nav.home()
            }
        }
    }

    BackHandler(enabled = !nav.atHome) { nav.back() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true },
    ) {
        val wide = maxWidth >= 720.dp
        CompositionLocalProvider(LocalWide provides wide, LocalLastTouch provides lastTouch) {
            CatalogTheme(ready?.catalog?.theme, wide) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                ) {
                    when (val s = state) {
                        ContentSource.State.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        is ContentSource.State.Broken -> BrokenContent(s.errors)
                        is ContentSource.State.Ready -> Column(Modifier.fillMaxSize()) {
                            TopBar(
                                state = s,
                                source = source,
                                nav = nav,
                                onHold = { overlay = Overlay.Pin },
                            )
                            AnimatedContent(
                                targetState = nav.current,
                                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                                label = "screen",
                            ) { route ->
                                Screen(route, s, source, nav)
                            }
                        }
                    }
                }
                when (overlay) {
                    Overlay.None -> Unit
                    Overlay.Pin -> PinDialog(
                        gate = pinGate,
                        expected = pin,
                        onDismiss = { overlay = Overlay.None },
                        onAccepted = { overlay = Overlay.Service },
                    )
                    Overlay.Service -> ServiceMenu(
                        state = state,
                        source = source,
                        kiosk = kiosk,
                        idleSeconds = idleSeconds,
                        onReload = { reload() },
                        onDismiss = { overlay = Overlay.None },
                    )
                }
            }
        }
    }
}

@Composable
private fun Screen(route: Route, state: ContentSource.State.Ready, source: ContentSource, nav: NavState) {
    val c = state.catalog
    when (route) {
        Route.Home -> HomeScreen(state, source, nav)
        is Route.Section -> c.section(route.sectionId)?.let { SectionScreen(it, state, source, nav) }
        is Route.Subsection -> c.subsection(route.sectionId, route.subsectionId)?.let {
            SubsectionScreen(route.sectionId, it, state, source, nav)
        }
        is Route.Item -> c.item(route.sectionId, route.subsectionId, route.itemId)?.let {
            ItemScreen(route, it, state, source, nav)
        }
    }
}

@Composable
private fun BrokenContent(errors: List<String>) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
    ) {
        Text("Каталог не загрузился", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Исправьте catalog.json и пересоберите приложение:",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        errors.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
    }
}
