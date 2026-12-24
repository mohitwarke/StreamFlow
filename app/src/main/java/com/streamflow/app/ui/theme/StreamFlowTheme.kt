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
    surface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFF161616),
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF000000),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFE2E8F0),
    muted = Color(0xFF94A3B8),
    focusBorder = Color(0xFF7DD3FC),
    cardBorder = Color(0xFF1F1F1F),
    favoriteGold = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    dangerSurface = Color(0xFF2D1216),
)

private val DarkSlatePalette = StreamFlowPalette(
    background = Color(0xFF0B0E14),
    surface = Color(0xFF141923),
    surfaceVariant = Color(0xFF1E2636),
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF06131D),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFE2E8F0),
    muted = Color(0xFF94A3B8),
    focusBorder = Color(0xFF7DD3FC),
    cardBorder = Color(0xFF283244),
    favoriteGold = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    dangerSurface = Color(0xFF3B1A1E),
)

object StreamFlowColors {
    private var activePalette by mutableStateOf(AmoledBlackPalette)

    fun apply(mode: AppThemeMode) {
        activePalette = when (mode) {
            AppThemeMode.AMOLED_BLACK -> AmoledBlackPalette
            AppThemeMode.DARK_SLATE -> DarkSlatePalette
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
    themeMode: AppThemeMode = AppThemeMode.AMOLED_BLACK,
    content: @Composable () -> Unit,
) {
    StreamFlowColors.apply(themeMode)

    when (formFactor) {
        DeviceFormFactor.TV -> {
            TvMaterialTheme(
                colorScheme = tvDarkColorScheme(
                    primary = StreamFlowColors.Primary,
                    onPrimary = StreamFlowColors.OnPrimary,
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
    }
}
