package com.streamflow.app.ui.components

import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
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
import com.streamflow.app.ui.theme.LocalScreenTransitionsEnabled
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
    compact: Boolean = false,
    badge: String? = null,
    status: String? = null,
    cycleBadgeWithStatus: Boolean = false,
) {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isActive = isFocused || isHovered || isPressed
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
            .heightIn(min = if (compact) 36.dp else 44.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .hoverable(interactionSource)
            .tvFocusEffect(
                focused = isActive,
                cornerRadius = if (compact) 18.dp else 24.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .pressFeedback(
                interactionSource = interactionSource,
                pressedScale = if (compact) 0.94f else 0.96f,
            )
            .background(containerColor, PillCapsuleShape)
            .border(1.dp, borderColor, PillCapsuleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(
                horizontal = if (compact) 8.dp else if (expandable) 12.dp else 18.dp,
                vertical = if (compact) 6.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 7.dp, Alignment.CenterHorizontally),
    ) {
        if (isLoading || icon != null) {
            LoadingActionGlyph(
                isLoading = isLoading,
                icon = icon,
                contentDescription = label,
                tint = contentColor,
                iconSize = if (compact) 16.dp else 20.dp,
                spinnerSize = if (compact) 14.dp else 18.dp,
            )
        }
        if (isExpanded) {
            Text(
                text = label,
                color = contentColor,
                style = if (compact) {
                    StreamFlowType.button.copy(fontSize = 12.sp, lineHeight = 15.sp)
                } else {
                    StreamFlowType.button
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val transitionsEnabled = LocalScreenTransitionsEnabled.current
            if (cycleBadgeWithStatus && badge != null && status != null) {
                var showStatus by remember(badge, status, transitionsEnabled) { mutableStateOf(false) }
                LaunchedEffect(badge, status, transitionsEnabled) {
                    if (!transitionsEnabled) {
                        showStatus = false
                        return@LaunchedEffect
                    }
                    while (true) {
                        delay(2_600L)
                        showStatus = !showStatus
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(PillCapsuleShape)
                        .background(contentColor.copy(alpha = if (showSolidWhite) 0.14f else 0.18f))
                        .padding(
                            horizontal = if (compact) 5.dp else 7.dp,
                            vertical = if (compact) 1.dp else 2.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = if (showStatus) status else badge,
                        transitionSpec = {
                            if (transitionsEnabled) {
                                (slideInVertically(tween(260)) { it } + fadeIn(tween(220))) togetherWith
                                    (slideOutVertically(tween(220)) { -it } + fadeOut(tween(180)))
                            } else {
                                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                            }
                        },
                        label = "actionBtnFlipBadge",
                    ) { text ->
                        Text(
                            text = text,
                            color = contentColor,
                            style = StreamFlowType.button.copy(
                                fontSize = if (compact) 10.sp else 11.sp,
                                lineHeight = if (compact) 12.sp else 13.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            } else {
                if (badge != null) {
                    Box(
                        modifier = Modifier
                            .clip(PillCapsuleShape)
                            .background(contentColor.copy(alpha = if (showSolidWhite) 0.14f else 0.18f))
                            .padding(
                                horizontal = if (compact) 5.dp else 7.dp,
                                vertical = if (compact) 1.dp else 2.dp,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = badge,
                            color = contentColor,
                            style = StreamFlowType.button.copy(
                                fontSize = if (compact) 10.sp else 11.sp,
                                lineHeight = if (compact) 12.sp else 13.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
                if (status != null) {
                    Text(
                        text = status,
                        color = contentColor.copy(alpha = 0.76f),
                        style = StreamFlowType.button.copy(
                            fontSize = if (compact) 11.sp else 12.sp,
                            lineHeight = if (compact) 14.sp else 15.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = if (compact) 112.dp else 220.dp),
                    )
                }
            }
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
    isLoading: Boolean = false,
    isSpinning: Boolean = false,
    size: Dp = 44.dp,
    iconSize: Dp = 21.dp,
    popKey: Any? = null,
) {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    val motionEnabled = LocalScreenTransitionsEnabled.current
    var isFocused by remember { mutableStateOf(false) }
    val iconPop = remember { Animatable(1f) }
    var lastPopKey by remember { mutableStateOf(popKey) }
    LaunchedEffect(popKey, motionEnabled) {
        if (lastPopKey != popKey) {
            lastPopKey = popKey
            if (motionEnabled) {
                iconPop.snapTo(0.72f)
                iconPop.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.48f, stiffness = 520f),
                )
            } else {
                iconPop.snapTo(1f)
            }
        }
    }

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
            .tvClickable(onClick = onClick, pressedScale = 0.94f)
            .background(containerColor, CircleShape)
            .border(1.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val spinAngle = rememberRefreshSpinAngle(isSpinning)
        if (isLoading) {
            LoadingActionGlyph(
                isLoading = true,
                icon = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                iconSize = iconSize,
                spinnerSize = (iconSize - 2.dp).coerceAtLeast(14.dp),
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = iconPop.value
                        scaleY = iconPop.value
                        rotationZ = spinAngle
                    },
            )
        }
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
            .pressScale(pressed = isPressed, pressedScale = 0.94f)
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
            .tvClickable(onClick = onClick, pressedScale = 0.98f)
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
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
