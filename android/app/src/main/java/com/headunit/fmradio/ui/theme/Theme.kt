package com.headunit.fmradio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Every colour, size and font the screen uses. Change a value here and it
 * changes everywhere. Layout settings (grid size, thresholds) are in
 * ui/LayoutConfig.kt.
 */

@Immutable
data class RadioColors(
    val background: Color = Color(0xFF15171B),
    val panel: Color = Color(0xFF23262C),
    val button: Color = Color(0xFF2D3138),
    val textPrimary: Color = Color(0xFFECEAE4),
    val textSecondary: Color = Color(0xFF9A988F),
    val accent: Color = Color(0xFF5DCAA5),
    val stationName: Color = Color(0xFF5DCAA5),
    val radioText: Color = Color(0xFFECEAE4),
    val selectedTile: Color = Color(0xFF173A31),
    val signalOff: Color = Color(0xFF3A3E45),
    val rulerTick: Color = Color(0xFF5F5E5A),
    val warning: Color = Color(0xFFEF9F27),
)

@Immutable
data class RadioDimens(
    val screenPadding: Dp = 16.dp,
    val sectionGap: Dp = 12.dp,
    val tileGap: Dp = 10.dp,
    val cornerRadius: Dp = 12.dp,
    /** Options (gear) button in the station panel's top-left corner. */
    val settingsButtonSize: Dp = 44.dp,
    val settingsIconSize: Dp = 28.dp,
    /** Station logo left of the frequency. */
    val panelLogoSize: Dp = 96.dp,
    val panelPadding: Dp = 18.dp,
    val buttonHeight: Dp = 72.dp,
    val buttonGap: Dp = 8.dp,
    val buttonIconSize: Dp = 32.dp,
    /** Space above the frequency, below the band/signal row. */
    val frequencyTopGap: Dp = 16.dp,
    val rulerHeight: Dp = 56.dp,
    val rulerInset: Dp = 16.dp,
    /** Space between the tuning ruler and the seek buttons, against accidental presses. */
    val rulerToButtonsGap: Dp = 32.dp,
    val selectedBorder: Dp = 2.dp,
    val tilePadding: Dp = 10.dp,
    val panelSignalBarWidth: Dp = 6.dp,
    val panelSignalHeight: Dp = 24.dp,
    val signalBarGap: Dp = 3.dp,
)

@Immutable
data class RadioTypography(
    /** Shrinks by itself if a frequency doesn't fit the panel's width. */
    val frequency: TextStyle = TextStyle(fontSize = 132.sp, fontWeight = FontWeight.Medium, lineHeight = 140.sp),
    val stationName: TextStyle = TextStyle(fontSize = 45.sp, fontWeight = FontWeight.Medium, lineHeight = 52.sp),
    val radioText: TextStyle = TextStyle(fontSize = 20.sp, lineHeight = 26.sp),
    val label: TextStyle = TextStyle(fontSize = 16.sp),
    val presetName: TextStyle = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium),
    val presetFrequency: TextStyle = TextStyle(fontSize = 18.sp),
    val rulerLabel: TextStyle = TextStyle(fontSize = 14.sp),
    val dialogBody: TextStyle = TextStyle(fontSize = 18.sp),
)

private val LocalRadioColors = staticCompositionLocalOf { RadioColors() }
private val LocalRadioDimens = staticCompositionLocalOf { RadioDimens() }
private val LocalRadioTypography = staticCompositionLocalOf { RadioTypography() }

/** Read the current theme values: `RadioTheme.colors.accent`, `RadioTheme.dimens.buttonHeight`, … */
object RadioTheme {
    val colors: RadioColors
        @Composable @ReadOnlyComposable get() = LocalRadioColors.current
    val dimens: RadioDimens
        @Composable @ReadOnlyComposable get() = LocalRadioDimens.current
    val typography: RadioTypography
        @Composable @ReadOnlyComposable get() = LocalRadioTypography.current
}

@Composable
fun RadioTheme(
    colors: RadioColors = RadioColors(),
    dimens: RadioDimens = RadioDimens(),
    typography: RadioTypography = RadioTypography(),
    content: @Composable () -> Unit,
) {
    // Material components (dialogs, switches, sliders) pick up the same colours.
    val materialColors = darkColorScheme(
        primary = colors.accent,
        onPrimary = colors.background,
        background = colors.background,
        onBackground = colors.textPrimary,
        surface = colors.panel,
        onSurface = colors.textPrimary,
        surfaceVariant = colors.button,
        onSurfaceVariant = colors.textSecondary,
        outline = colors.textSecondary,
    )
    CompositionLocalProvider(
        LocalRadioColors provides colors,
        LocalRadioDimens provides dimens,
        LocalRadioTypography provides typography,
    ) {
        MaterialTheme(colorScheme = materialColors, content = content)
    }
}
