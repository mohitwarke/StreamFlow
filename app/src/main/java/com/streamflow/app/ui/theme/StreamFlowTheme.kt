package com.streamflow.app.ui.theme

import androidx.compose.material3.MaterialTheme as MobileMaterialTheme
import androidx.compose.material3.darkColorScheme as mobileDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme
import com.streamflow.app.core.common.DeviceFormFactor

object StreamFlowColors {
    val Background = Color(0xFF0B0E14)
    val Surface = Color(0xFF141923)
    val SurfaceVariant = Color(0xFF1E2636)
    val Primary = Color(0xFF38BDF8)
    val OnPrimary = Color(0xFF06131D)
    val OnBackground = Color(0xFFF1F5F9)
    val OnSurface = Color(0xFFE2E8F0)
    val Muted = Color(0xFF94A3B8)
    val FocusBorder = Color(0xFF7DD3FC)
    val CardBorder = Color(0xFF283244)
    val FavoriteGold = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
    val DangerSurface = Color(0xFF3B1A1E)
}

private val MobileDarkColors = mobileDarkColorScheme(
    primary = StreamFlowColors.Primary,
    onPrimary = StreamFlowColors.OnPrimary,
    background = StreamFlowColors.Background,
    onBackground = StreamFlowColors.OnBackground,
    surface = StreamFlowColors.Surface,
    onSurface = StreamFlowColors.OnSurface,
    surfaceVariant = StreamFlowColors.SurfaceVariant,
    onSurfaceVariant = StreamFlowColors.Muted,
)

private val TvDarkColors = tvDarkColorScheme(
    primary = StreamFlowColors.Primary,
    onPrimary = StreamFlowColors.OnPrimary,
    background = StreamFlowColors.Background,
    onBackground = StreamFlowColors.OnBackground,
    surface = StreamFlowColors.Surface,
    onSurface = StreamFlowColors.OnSurface,
    surfaceVariant = StreamFlowColors.SurfaceVariant,
    onSurfaceVariant = StreamFlowColors.Muted,
)

@Composable
fun StreamFlowTheme(
    formFactor: DeviceFormFactor,
    content: @Composable () -> Unit,
) {
    when (formFactor) {
        DeviceFormFactor.TV -> {
            TvMaterialTheme(
                colorScheme = TvDarkColors,
                content = content,
            )
        }
        DeviceFormFactor.MOBILE -> {
            MobileMaterialTheme(
                colorScheme = MobileDarkColors,
                content = content,
            )
        }
    }
}
