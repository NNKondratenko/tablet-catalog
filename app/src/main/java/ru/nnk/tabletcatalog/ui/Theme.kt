package ru.nnk.tabletcatalog.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ru.nnk.tabletcatalog.content.ThemeColors

/** True on a tablet-sized window: two-pane item card, breadcrumbs, larger type. */
val LocalWide = compositionLocalOf { false }

val Ink = Color(0xFF1F2421)
val InkSoft = Color(0xFF5C625E)
val Line = Color(0xFFDCD6CC)
val Tile = Color(0xFFE7E1D7)

@Composable
fun CatalogTheme(colors: ThemeColors?, wide: Boolean, content: @Composable () -> Unit) {
    val accent = Color(colors?.accent ?: 0xFF2F4A3A)
    val background = Color(colors?.background ?: 0xFFF4F1EC)
    val onAccent = if (accent.luminance() > 0.5f) Ink else Color.White
    val scheme = lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = accent.copy(alpha = 0.14f),
        onSecondaryContainer = Ink,
        background = background,
        onBackground = Ink,
        surface = background,
        onSurface = Ink,
        surfaceVariant = Tile,
        onSurfaceVariant = InkSoft,
        surfaceContainerHigh = Color.White,
        outline = Line,
    )
    val k = if (wide) 1.15f else 1f
    val type = Typography(
        displaySmall = TextStyle(fontSize = (34 * k).sp, lineHeight = (40 * k).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        headlineSmall = TextStyle(fontSize = (24 * k).sp, lineHeight = (30 * k).sp, fontWeight = FontWeight.SemiBold),
        titleLarge = TextStyle(fontSize = (20 * k).sp, lineHeight = (26 * k).sp, fontWeight = FontWeight.SemiBold),
        titleMedium = TextStyle(fontSize = (17 * k).sp, lineHeight = (22 * k).sp, fontWeight = FontWeight.Medium),
        bodyLarge = TextStyle(fontSize = (16 * k).sp, lineHeight = (25 * k).sp),
        bodyMedium = TextStyle(fontSize = (14 * k).sp, lineHeight = (20 * k).sp),
        labelLarge = TextStyle(fontSize = (14 * k).sp, lineHeight = (20 * k).sp, fontWeight = FontWeight.Medium),
    )
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
