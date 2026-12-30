package com.streamflow.app.ui.theme

import androidx.compose.material3.MaterialTheme as MobileMaterialTheme
import androidx.compose.material3.darkColorScheme as mobileDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.data.model.AppThemeMode

data class StreamFlowPalette(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val onBackground: Color,
    val onSurface: Color,
    val muted: Color,
    val focusBorder: Color,
    val cardBorder: Color,
    val favoriteGold: Color,
    val danger: Color,
    val dangerSurface: Color,
)

private val AmoledBlackPalette = StreamFlowPalette(
    background = Color(0xFF000000),
    surface = Color(0xFF111114),
    surfaceVariant = Color(0xFF1F1F24),
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFE5E5EA),
    muted = Color(0xFF8E8E93),
    focusBorder = Color(0xFFFFFFFF),
    cardBorder = Color(0xFF2C2C31),
    favoriteGold = Color(0xFFFFD60A),
    danger = Color(0xFFFF453A),
    dangerSurface = Color(0xFF3A1214),
)

private val AppleTvCharcoalPalette = StreamFlowPalette(
    background = Color(0xFF111114),
    surface = Color(0xFF1C1C22),
    surfaceVariant = Color(0xFF282830),
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFEBEBF0),
    muted = Color(0xFF9898A0),
    focusBorder = Color(0xFFFFFFFF),
    cardBorder = Color(0xFF34343D),
    favoriteGold = Color(0xFFFFD60A),
    danger = Color(0xFFFF453A),
    dangerSurface = Color(0xFF3A1214),
)

private val DarkSlatePalette = StreamFlowPalette(
    background = Color(0xFF0C1118),
    surface = Color(0xFF141C27),
    surfaceVariant = Color(0xFF202B3A),
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFE5E9F0),
    muted = Color(0xFF939EAE),
    focusBorder = Color(0xFFFFFFFF),
    cardBorder = Color(0xFF2A3648),
    favoriteGold = Color(0xFFFFD60A),
    danger = Color(0xFFFF453A),
    dangerSurface = Color(0xFF3A1214),
)

private val WarmObsidianPalette = StreamFlowPalette(
    background = Color(0xFF120E0D),
    surface = Color(0xFF1E1816),
    surfaceVariant = Color(0xFF2A2220),
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFEDE6E4),
    muted = Color(0xFFA09591),
    focusBorder = Color(0xFFFFFFFF),
    cardBorder = Color(0xFF382E2B),
    favoriteGold = Color(0xFFFFD60A),
    danger = Color(0xFFFF453A),
    dangerSurface = Color(0xFF3A1214),
)

object StreamFlowColors {
    private var activePalette by mutableStateOf(AppleTvCharcoalPalette)

    fun apply(mode: AppThemeMode) {
        activePalette = when (mode) {
            AppThemeMode.AMOLED_BLACK -> AmoledBlackPalette
            AppThemeMode.APPLE_TV_CHARCOAL -> AppleTvCharcoalPalette
            AppThemeMode.DARK_SLATE -> DarkSlatePalette
            AppThemeMode.WARM_OBSIDIAN -> WarmObsidianPalette
        }
    }

    val Background: Color get() = activePalette.background
    val Surface: Color get() = activePalette.surface
    val SurfaceVariant: Color get() = activePalette.surfaceVariant
    val Primary: Color get() = activePalette.primary
    val OnPrimary: Color get() = activePalette.onPrimary
    val OnBackground: Color get() = activePalette.onBackground
    val OnSurface: Color get() = activePalette.onSurface
    val Muted: Color get() = activePalette.muted
    val FocusBorder: Color get() = activePalette.focusBorder
    val CardBorder: Color get() = activePalette.cardBorder
    val FavoriteGold: Color get() = activePalette.favoriteGold
    val Danger: Color get() = activePalette.danger
    val DangerSurface: Color get() = activePalette.dangerSurface
}

@Composable
fun StreamFlowTheme(
    formFactor: DeviceFormFactor,
    themeMode: AppThemeMode = AppThemeMode.APPLE_TV_CHARCOAL,
    content: @Composable () -> Unit,
) {
    // Only mutate the snapshot-backed palette when the mode actually changes, avoiding a
    // redundant global write on every theme recomposition.
    androidx.compose.runtime.remember(themeMode) {
        StreamFlowColors.apply(themeMode)
        themeMode
    }

    when (formFactor) {
        DeviceFormFactor.TV -> {
            TvMaterialTheme(
                colorScheme = tvDarkColorScheme(
                    primary = StreamFlowColors.Primary,
                    onPrimary = StreamFlowColors.OnPrimary,
                    secondary = Color.White,
                    onSecondary = Color.Black,
                    background = StreamFlowColors.Background,
                    onBackground = StreamFlowColors.OnBackground,
                    surface = StreamFlowColors.Surface,
                    onSurface = StreamFlowColors.OnSurface,
                    surfaceVariant = StreamFlowColors.SurfaceVariant,
                    onSurfaceVariant = StreamFlowColors.Muted,
                ),
                content = content,
            )
        }
        DeviceFormFactor.MOBILE -> {
            MobileMaterialTheme(
                colorScheme = mobileDarkColorScheme(
                    primary = StreamFlowColors.Primary,
                    onPrimary = StreamFlowColors.OnPrimary,
                    primaryContainer = StreamFlowColors.Primary.copy(alpha = 0.22f),
                    onPrimaryContainer = StreamFlowColors.OnBackground,
                    secondary = Color.White,
                    onSecondary = Color.Black,
                    secondaryContainer = StreamFlowColors.SurfaceVariant,
                    onSecondaryContainer = StreamFlowColors.OnBackground,
                    background = StreamFlowColors.Background,
                    onBackground = StreamFlowColors.OnBackground,
                    surface = StreamFlowColors.Surface,
                    onSurface = StreamFlowColors.OnSurface,
                    surfaceVariant = StreamFlowColors.SurfaceVariant,
                    onSurfaceVariant = StreamFlowColors.Muted,
                    surfaceContainer = StreamFlowColors.Surface,
                    surfaceContainerHigh = StreamFlowColors.SurfaceVariant,
                    surfaceContainerLow = StreamFlowColors.Surface,
                    outline = StreamFlowColors.CardBorder,
                    outlineVariant = StreamFlowColors.CardBorder.copy(alpha = 0.6f),
                ),
                content = content,
            )
        }
    }
}
