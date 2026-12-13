package com.btsoftware.launcher.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.btsoftware.launcher.core.launcherGraph
import com.btsoftware.launcher.data.model.LauncherConfig
import com.btsoftware.launcher.data.model.ThemeName
import com.btsoftware.launcher.data.model.ThemeTokens
import kotlinx.coroutines.delay
import java.util.Calendar

// ---------------------------------------------------------------------------
// Colour definitions for the 5 instant-switchable themes
// ---------------------------------------------------------------------------

object Palette {
    val AmoledBlack = Color(0xFF000000)
    val Ink = Color(0xFF0B0D12)
    val TerminalGreen = Color(0xFF35FFA8)
    val TerminalDim = Color(0xFF0E1F18)
    val GlassSurface = Color(0xCC14161C)
    val GlassBorder = Color(0x55FFFFFF)
    val PurpleAccent = Color(0xFF7C4DFF)
    val BlueAccent = Color(0xFF4D8CFF)
    val CyanAccent = Color(0xFF37D5FF)
    val Amber = Color(0xFFFFB300)
    val Danger = Color(0xFFFF5252)
    val TextPrimary = Color(0xFFF4F6FA)
    val TextSecondary = Color(0xFFAEB4C2)
    val Mono = Color(0xFFE8E8E8)
    val MonoDim = Color(0xFF9A9A9A)
    val MaterialYouBlue = Color(0xFF4F8CFF)
}

/** Returns the immutable colour tokens for the active theme. */
fun themeTokens(name: ThemeName): ThemeTokens = when (name) {
    ThemeName.TACTILE_GLASS_HUD -> ThemeTokens(
        name = name,
        background = Color.Transparent, // live wallpaper stays visible
        surface = Palette.GlassSurface,
        surfaceVariant = Color(0xB31B1E26),
        onSurface = Palette.TextPrimary,
        onSurfaceVariant = Palette.TextSecondary,
        accent = Palette.CyanAccent,
        accentAlt = Palette.PurpleAccent,
        outline = Palette.GlassBorder,
        isLight = false,
        scrimAlpha = 0.55f
    )
    ThemeName.AMOLED_STEALTH -> ThemeTokens(
        name = name,
        background = Palette.AmoledBlack,
        surface = Color(0xF20F1013),
        surfaceVariant = Color(0xFF16171B),
        onSurface = Color(0xFFEDEDED),
        onSurfaceVariant = Color(0xFF8A8A8A),
        accent = Color(0xFFB0B0B0),
        accentAlt = Color(0xFF6E6E6E),
        outline = Color(0x3AFFFFFF),
        isLight = false,
        scrimAlpha = 0.75f
    )
    ThemeName.CYBER_DEV_TERMINAL -> ThemeTokens(
        name = name,
        background = Palette.AmoledBlack,
        surface = Palette.TerminalDim,
        surfaceVariant = Color(0xFF12261E),
        onSurface = Palette.TerminalGreen,
        onSurfaceVariant = Color(0xFF7FE7C0),
        accent = Palette.TerminalGreen,
        accentAlt = Color(0xFF00E5A0),
        outline = Color(0x3335FFA8),
        isLight = false,
        scrimAlpha = 0.70f
    )
    ThemeName.MATERIAL_YOU_DYNAMIC -> ThemeTokens(
        name = name,
        background = Color(0xFF10131A),
        surface = Color(0xFF1B1F27),
        surfaceVariant = Color(0xFF252A34),
        onSurface = Color(0xFFE7EAF1),
        onSurfaceVariant = Color(0xFFAFB6C4),
        accent = Palette.MaterialYouBlue,
        accentAlt = Palette.PurpleAccent,
        outline = Color(0x33FFFFFF),
        isLight = false,
        scrimAlpha = 0.60f
    )
    ThemeName.MONOCHROME_STUDY_FOCUS -> ThemeTokens(
        name = name,
        background = Palette.AmoledBlack,
        surface = Color(0xF2141416),
        surfaceVariant = Color(0xFF1D1D20),
        onSurface = Palette.Mono,
        onSurfaceVariant = Palette.MonoDim,
        accent = Color.White,
        accentAlt = Palette.MonoDim,
        outline = Color(0x33FFFFFF),
        isLight = false,
        scrimAlpha = 0.72f
    )
}

/** CompositionLocal providing the active tokens at any depth. */
val LocalThemeTokens = compositionLocalOf { themeTokens(ThemeName.TACTILE_GLASS_HUD) }

/** Convenience accessors. */
object T {
    val tokens: ThemeTokens @Composable get() = LocalThemeTokens.current
    val accent: Color @Composable get() = LocalThemeTokens.current.accent
    val surface: Color @Composable get() = LocalThemeTokens.current.surface
    val onSurface: Color @Composable get() = LocalThemeTokens.current.onSurface
}

// ---------------------------------------------------------------------------
// Theme composable
// ---------------------------------------------------------------------------

/**
 * Resolves the active [ThemeTokens] — including the scheduled Auto-Monochrome
 * study block (e.g. 03:00–05:30) — and provides them down the tree.
 */
@Composable
fun BTLauncherTheme(content: @Composable () -> Unit) {
    val graph = LocalContext.current.launcherGraph
    val config by graph.config.collectAsState()
    var tokens by remember { mutableStateOf(themeTokens(config.theme)) }

    // Re-evaluate every minute so the auto-monochrome schedule flips on time.
    LaunchedEffect(config) {
        while (true) {
            tokens = resolveTokens(config)
            delay(60_000)
        }
    }

    val colorScheme = darkColorScheme(
        primary = tokens.accent,
        onPrimary = Color.Black,
        secondary = tokens.accentAlt,
        background = if (tokens.background == Color.Transparent) Color(0xFF10131A) else tokens.background,
        onBackground = tokens.onSurface,
        surface = if (tokens.surface == Color.Transparent) Color(0xFF14161C) else tokens.surface,
        onSurface = tokens.onSurface,
        surfaceVariant = tokens.surfaceVariant,
        onSurfaceVariant = tokens.onSurfaceVariant,
        outline = tokens.outline
    )

    CompositionLocalProvider(LocalThemeTokens provides tokens) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}

/** Applies the auto-monochrome study schedule when enabled. */
internal fun resolveTokens(config: LauncherConfig): ThemeTokens {
    val base = themeTokens(config.theme)
    if (!config.autoMonochromeEnabled) return base
    val now = Calendar.getInstance()
    val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val start = config.monoStartHour * 60 + config.monoStartMinute
    val end = config.monoEndHour * 60 + config.monoEndMinute
    val inWindow = if (start <= end) minutes in start..end else minutes >= start || minutes < end
    return if (inWindow) themeTokens(ThemeName.MONOCHROME_STUDY_FOCUS) else base
}

/** Material You dynamic colour (Android 12+); falls back to the static theme. */
@Composable
fun dynamicTokensAvailable(context: Context = LocalContext.current): Boolean =
    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

@Composable
fun rememberDynamicColorScheme(enabled: Boolean): androidx.compose.material3.ColorScheme? {
    val context = LocalContext.current
    return remember(enabled) {
        if (enabled && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            androidx.compose.material3.dynamicDarkColorScheme(context)
        } else null
    }
}

/** Optional @Immutable marker for theme-adjacent UI state. */
@Immutable
data class ThemeState(val tokens: ThemeTokens)
