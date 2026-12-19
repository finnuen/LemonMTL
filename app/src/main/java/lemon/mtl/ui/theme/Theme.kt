package lemon.mtl.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Colours for one UI surface. The shape comes from the desktop app the port
 * grew from; the palettes below are Lemon MTL's own, picked in Settings.
 */
@Immutable
data class LemonColors(
    val background: Color,
    val foreground: Color,
    val card: Color,
    val popover: Color,
    val primary: Color,
    val primaryForeground: Color,
    val secondary: Color,
    val muted: Color,
    val mutedForeground: Color,
    val accent: Color,
    val accentForeground: Color,
    val destructive: Color,
    val info: Color,
    val border: Color,
    val input: Color,
    val titlebar: Color,
    val panel: Color,
    val well: Color,
    val floating: Color,
    val toolbar: Color,
    val canvas: Color,
    val regionStroke: Color,
)

/**
 * The light surface: white cards on white, with the palette carrying the
 * identity through the accent, primary and title bar.
 */
private fun light(
    primary: Long,
    primaryForeground: Long,
    accent: Long,
    accentForeground: Long,
    destructive: Long,
    titlebar: Long,
) = LemonColors(
    background = Color(0xFFFFFFFF),
    foreground = Color(0xFF111111),
    card = Color(0xFFFFFFFF),
    popover = Color(0xFFFFFFFF),
    primary = Color(primary),
    primaryForeground = Color(primaryForeground),
    secondary = Color(0xFFF3F3F3),
    muted = Color(0xFFF4F4F4),
    mutedForeground = Color(0xFF626262),
    accent = Color(accent),
    accentForeground = Color(accentForeground),
    destructive = Color(destructive),
    info = Color(0xFF1F6FEB),
    border = Color(0xFFE5E5E5),
    input = Color(0xFFD3D3D3),
    titlebar = Color(titlebar),
    panel = Color(0xFFFFFFFF),
    well = Color(0xFFF2F2F2),
    floating = Color(0xFFFFFFFF),
    toolbar = Color(0xFFFFFFFF),
    // White paper on a white canvas has no visible page edge, and a plain grey
    // reads as "unstyled". A 15 % wash of the palette's primary is enough to
    // see the page against it and still belongs to the theme.
    canvas = Color(primary).copy(alpha = 0.15f).compositeOver(Color.White),
    regionStroke = Color(0xFF1473E6),
)

/** The dark surface: black canvas, tinted title bar, bright palette accent. */
private fun dark(
    primary: Long,
    primaryForeground: Long,
    accent: Long,
    accentForeground: Long,
    destructive: Long,
    titlebar: Long,
) = LemonColors(
    background = Color(0xFF000000),
    foreground = Color(0xFFF5F5F5),
    card = Color(0xFF0B0B0B),
    popover = Color(0xFF111111),
    primary = Color(primary),
    primaryForeground = Color(primaryForeground),
    secondary = Color(0xFF171717),
    muted = Color(0xFF171717),
    mutedForeground = Color(0xFFA5A5A5),
    accent = Color(accent),
    accentForeground = Color(accentForeground),
    destructive = Color(destructive),
    info = Color(0xFF6EA8FE),
    border = Color(0xFF2A2A2A),
    input = Color(0xFF404040),
    titlebar = Color(titlebar),
    panel = Color(0xFF0B0B0B),
    well = Color(0xFF161616),
    floating = Color(0xFF111111),
    toolbar = Color(0xFF000000),
    canvas = Color(0xFF000000),
    regionStroke = Color(0xFF1473E6),
)

private class Palette(val light: LemonColors, val dark: LemonColors)

/**
 * The palettes offered in Settings → Theme. "rose" is the original look;
 * the rest are Lemon MTL's own. [labels] is what the picker shows, in order.
 */
object LemonThemes {

    val labels: List<Pair<String, String>> = listOf(
        "rose" to "Rose",
        "lemon" to "Lemon",
        "ocean" to "Ocean",
        "slate" to "Slate",
        "forest" to "Forest",
    )

    private val palettes: Map<String, Palette> = mapOf(
        "rose" to Palette(
            light = light(0xFFD85B6A, 0xFFFFFFFF, 0xFFFFF0F2, 0xFF9E3C4C, 0xFFBD3F4D, 0xFFFFF6F7),
            dark = dark(0xFFF07B89, 0xFF1F080C, 0xFF3B151B, 0xFFFFC4CB, 0xFFFF8B94, 0xFF100C0E),
        ),
        "lemon" to Palette(
            light = light(0xFFA05F00, 0xFFFFFFFF, 0xFFFFF6D6, 0xFF6B5200, 0xFFBD3F4D, 0xFFFFFAE8),
            dark = dark(0xFFF2C14E, 0xFF231A00, 0xFF3A2E00, 0xFFFFE9A8, 0xFFFF8B94, 0xFF12100A),
        ),
        "ocean" to Palette(
            light = light(0xFF1F6FEB, 0xFFFFFFFF, 0xFFE8F0FF, 0xFF174EA6, 0xFFBD3F4D, 0xFFF1F7FF),
            dark = dark(0xFF6EA8FE, 0xFF06152E, 0xFF0E2A4D, 0xFFBFD6FF, 0xFFFF8B94, 0xFF0A1017),
        ),
        "slate" to Palette(
            light = light(0xFF4B5563, 0xFFFFFFFF, 0xFFF1F2F4, 0xFF374151, 0xFFBD3F4D, 0xFFF7F7F8),
            dark = dark(0xFFB7BEC7, 0xFF14181D, 0xFF24282E, 0xFFDDE2E8, 0xFFFF8B94, 0xFF0E1013),
        ),
        "forest" to Palette(
            light = light(0xFF2E7D4F, 0xFFFFFFFF, 0xFFE9F6EE, 0xFF1E5A39, 0xFFBD3F4D, 0xFFF3FAF6),
            dark = dark(0xFF74C69D, 0xFF08170F, 0xFF153525, 0xFFB7E4CC, 0xFFFF8B94, 0xFF0A120D),
        ),
    )

    fun colors(palette: String, dark: Boolean): LemonColors {
        val paletteColors = palettes[palette] ?: palettes.getValue("ocean")
        return if (dark) paletteColors.dark else paletteColors.light
    }
}

val LocalLemon = staticCompositionLocalOf { LemonThemes.colors("ocean", true) }

@Composable
fun LemonTheme(theme: String, palette: String = "ocean", content: @Composable () -> Unit) {
    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val colors = LemonThemes.colors(palette, dark)
    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.primary,
            onPrimary = colors.primaryForeground,
            background = colors.background,
            onBackground = colors.foreground,
            surface = colors.panel,
            onSurface = colors.foreground,
            surfaceVariant = colors.muted,
            onSurfaceVariant = colors.mutedForeground,
            outline = colors.border,
            error = colors.destructive,
        )
    } else {
        lightColorScheme(
            primary = colors.primary,
            onPrimary = colors.primaryForeground,
            background = colors.background,
            onBackground = colors.foreground,
            surface = colors.panel,
            onSurface = colors.foreground,
            surfaceVariant = colors.muted,
            onSurfaceVariant = colors.mutedForeground,
            outline = colors.border,
            error = colors.destructive,
        )
    }
    CompositionLocalProvider(LocalLemon provides colors) {
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            if (!view.isInEditMode) {
                val window = (view.context as? android.app.Activity)?.window
                if (window != null) {
                    val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !dark
                    controller.isAppearanceLightNavigationBars = !dark
                }
            }
        }
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Text styles used across the app; the desktop UI is 9–13 px. */
object LemonType {
    val title = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
    val pageTitle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    val heading = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal)
    val label = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
    val small = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Normal)
    val tiny = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Normal)
    val fieldLabel = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp)
    val mono = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace)
}
