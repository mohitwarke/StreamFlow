package com.streamflow.app.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.ui.theme.StreamFlowColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Universal button that responds to BOTH touch clicks (smartphones) and D-pad OK/Enter focus (Android TV).
 * Avoids androidx.tv.material3.Surface's touch-ignoring behavior on shared TV + Mobile overlays/dialogs.
 */
@Composable
fun UniversalActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isPrimary: Boolean = false,
    isHighlighted: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }

    val containerColor = when {
        isFocused -> StreamFlowColors.Primary
        isPrimary -> StreamFlowColors.SurfaceVariant
        isHighlighted -> StreamFlowColors.Primary.copy(alpha = 0.18f)
        else -> StreamFlowColors.Surface
    }
    val contentColor = when {
        isFocused -> StreamFlowColors.OnPrimary
        isPrimary || isHighlighted -> StreamFlowColors.Primary
        else -> StreamFlowColors.OnSurface
    }
    val borderColor = when {
        isFocused -> StreamFlowColors.FocusBorder
        isHighlighted -> StreamFlowColors.Primary
        else -> StreamFlowColors.CardBorder
    }

    Row(
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(containerColor)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(10.dp),
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = label,
            color = contentColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun UniversalIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }

    val containerColor = when {
        isFocused -> StreamFlowColors.Primary
        isPrimary -> StreamFlowColors.SurfaceVariant
        else -> StreamFlowColors.Surface.copy(alpha = 0.9f)
    }
    val contentColor = when {
        isFocused -> StreamFlowColors.OnPrimary
        isPrimary -> StreamFlowColors.Primary
        else -> StreamFlowColors.OnSurface
    }

    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(containerColor)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) StreamFlowColors.FocusBorder else StreamFlowColors.CardBorder,
                shape = RoundedCornerShape(10.dp),
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick),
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

    val containerColor = when {
        isPressed || isFocused -> StreamFlowColors.Primary
        else -> StreamFlowColors.Surface.copy(alpha = 0.9f)
    }
    val contentColor = when {
        isPressed || isFocused -> StreamFlowColors.OnPrimary
        else -> StreamFlowColors.OnSurface
    }

    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(containerColor)
            .border(
                width = if (isFocused || isPressed) 2.dp else 1.dp,
                color = if (isFocused || isPressed) StreamFlowColors.FocusBorder else StreamFlowColors.CardBorder,
                shape = RoundedCornerShape(10.dp),
            )
            .onFocusChanged {
                isFocused = it.isFocused
                if (!it.isFocused) isPressed = false
            }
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
        isFocused -> StreamFlowColors.Primary
        isSelected -> StreamFlowColors.SurfaceVariant
        else -> StreamFlowColors.Background
    }
    val titleColor = when {
        isFocused -> StreamFlowColors.OnPrimary
        isSelected -> StreamFlowColors.Primary
        else -> StreamFlowColors.OnSurface
    }
    val subtitleColor = if (isFocused) StreamFlowColors.OnPrimary.copy(alpha = 0.85f) else StreamFlowColors.Muted

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(containerColor)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) StreamFlowColors.FocusBorder else StreamFlowColors.CardBorder,
                shape = RoundedCornerShape(10.dp),
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = if (isSelected) "✓  $title" else title,
            color = titleColor,
            fontSize = 15.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Normal,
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
