package com.streamflow.app.ui.components

import android.view.KeyEvent
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val FocusedFill = Color.White
private val FocusedContent = Color.Black
private val ObsidianGlassFill = Color(0xFF0E0E12).copy(alpha = 0.72f)
private val ObsidianPrimaryFill = Color.Black.copy(alpha = 0.72f)
private val ObsidianGlassBorder = Color.White.copy(alpha = 0.14f)
private val ObsidianPrimaryBorder = Color.White.copy(alpha = 0.28f)
private val PillCapsuleShape = RoundedCornerShape(50)

/**
 * Unified Apple TV-style capsule button for BOTH TV D-pad focus and mobile touch:
 * - On TV, ALL unfocused buttons stay dark/obsidian glass so only the currently focused button pops pure white.
 * - On mobile touch (no D-pad focus), primary actions retain crisp white fill for clear visual hierarchy.
 */
@Composable
fun UniversalActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isPrimary: Boolean = false,
    isHighlighted: Boolean = false,
    isLoading: Boolean = false,
    expandable: Boolean = false,
) {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isActive = isFocused || isHovered || (expandable && isPressed)
    val isExpanded = !expandable || isActive

    val showSolidWhite = isActive || (!isTv && isPrimary)
    val colorSpec = tween<Color>(durationMillis = 135, easing = AppleTvEaseOut)
    val containerColor = animatedFocusColor(
        targetValue = when {
            showSolidWhite -> FocusedFill
            isPrimary -> ObsidianPrimaryFill
            isHighlighted -> Color.White.copy(alpha = 0.20f)
            else -> ObsidianGlassFill
        },
        animate = !isTv,
        animationSpec = colorSpec,
        label = "actionBtnBg",
    )
    val contentColor = animatedFocusColor(
        targetValue = when {
            showSolidWhite -> FocusedContent
            else -> Color.White.copy(alpha = 0.94f)
        },
        animate = !isTv,
        animationSpec = colorSpec,
        label = "actionBtnFg",
    )
    val borderColor = animatedFocusColor(
        targetValue = when {
            showSolidWhite -> Color.Transparent
            isPrimary -> ObsidianPrimaryBorder
            isHighlighted -> Color.White.copy(alpha = 0.30f)
            else -> ObsidianGlassBorder
        },
        animate = !isTv,
        animationSpec = colorSpec,
        label = "actionBtnBorder",
    )

    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .hoverable(interactionSource)
            .tvFocusEffect(
                focused = isActive,
                cornerRadius = 24.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .background(containerColor, PillCapsuleShape)
            .border(1.dp, borderColor, PillCapsuleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(
                horizontal = if (expandable) 12.dp else 18.dp,
                vertical = 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = contentColor,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
        }
        if (isExpanded) {
            Text(
                text = label,
                color = contentColor,
                style = StreamFlowType.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun UniversalIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    size: Dp = 44.dp,
    iconSize: Dp = 21.dp,
) {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    var isFocused by remember { mutableStateOf(false) }

    val showSolidWhite = isFocused || (!isTv && isPrimary)
    val colorSpec = tween<Color>(durationMillis = 135, easing = AppleTvEaseOut)
    val containerColor = animatedFocusColor(
        targetValue = when {
            showSolidWhite -> FocusedFill
            isPrimary -> ObsidianPrimaryFill
            else -> ObsidianGlassFill
        },
        animate = !isTv,
        animationSpec = colorSpec,
        label = "iconBtnBg",
    )
    val contentColor = animatedFocusColor(
        targetValue = when {
            showSolidWhite -> FocusedContent
            else -> Color.White.copy(alpha = 0.94f)
        },
        animate = !isTv,
        animationSpec = colorSpec,
        label = "iconBtnFg",
    )
    val borderColor = animatedFocusColor(
        targetValue = when {
            showSolidWhite -> Color.Transparent
            isPrimary -> ObsidianPrimaryBorder
            else -> ObsidianGlassBorder
        },
        animate = !isTv,
        animationSpec = colorSpec,
        label = "iconBtnBorder",
    )

    Box(
        modifier = modifier
            .size(size)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = size / 2,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .background(containerColor, CircleShape)
            .border(1.dp, borderColor, CircleShape)
            .tvClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Icon button that supports continuous hold-to-repeat seeking on BOTH touch (long-hold)
 * and Android TV remotes (holding OK/Enter sends repeated KeyDown events).
 */
@Composable
fun UniversalRepeatableIconButton(
    icon: ImageVector,
    contentDescription: String,
    onStep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    var isPressed by remember { mutableStateOf(false) }
    val latestOnStep by rememberUpdatedState(onStep)
    val scope = rememberCoroutineScope()

    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    val isActive = isPressed || isFocused
    val colorSpec = tween<Color>(durationMillis = 120, easing = AppleTvEaseOut)
    val containerColor = animatedFocusColor(
        targetValue = if (isActive) FocusedFill else ObsidianGlassFill,
        animate = !isTv,
        animationSpec = colorSpec,
        label = "repeatBtnBg",
    )
    val contentColor = animatedFocusColor(
        targetValue = if (isActive) FocusedContent else Color.White.copy(alpha = 0.92f),
        animate = !isTv,
        animationSpec = colorSpec,
        label = "repeatBtnFg",
    )
    val borderColor = animatedFocusColor(
        targetValue = if (isActive) Color.Transparent else ObsidianGlassBorder,
        animate = !isTv,
        animationSpec = colorSpec,
        label = "repeatBtnBorder",
    )

    Box(
        modifier = modifier
            .size(44.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 22.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .background(containerColor, CircleShape)
            .border(1.dp, borderColor, CircleShape)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val code = keyEvent.nativeKeyEvent.keyCode
                if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                    when (keyEvent.type) {
                        KeyEventType.KeyDown -> {
                            isPressed = true
                            latestOnStep()
                            true
                        }
                        KeyEventType.KeyUp -> {
                            isPressed = false
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        latestOnStep()
                        val repeatJob = scope.launch {
                            delay(340L)
                            while (true) {
                                latestOnStep()
                                delay(200L)
                            }
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            repeatJob.cancel()
                            isPressed = false
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
fun UniversalDialogRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    isSelected: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }

    val containerColor = when {
        isFocused -> FocusedFill
        isSelected -> Color.White.copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val titleColor = if (isFocused) FocusedContent else StreamFlowColors.OnBackground
    val subtitleColor = if (isFocused) FocusedContent.copy(alpha = 0.68f) else StreamFlowColors.Muted

    Column(
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 14.dp,
                focusedScale = 1.02f,
                ringWidth = 0.dp,
            )
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = if (isSelected) "✓  $title" else title,
            color = titleColor,
            fontSize = 15.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = subtitleColor,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
