package com.streamflow.app.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

private val QuickUrlSuffixes = listOf(".com", ".tv", ".pk", ".org", ".net", ".io")

@Composable
fun TvAddEditWebsiteDialog(
    editingWebsite: WebsiteItem?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        normalizedUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode?,
        renderMode: WebsiteRenderMode,
    ) -> Unit,
) {
    var name by remember(editingWebsite) { mutableStateOf(editingWebsite?.name.orEmpty()) }
    var urlInput by remember(editingWebsite) { mutableStateOf(editingWebsite?.url.orEmpty()) }
    var selectedCategory by remember(editingWebsite) {
        mutableStateOf(editingWebsite?.category ?: WebsiteCategory.CUSTOM)
    }
    var preferredUserAgent by remember(editingWebsite) {
        mutableStateOf(editingWebsite?.preferredUserAgent)
    }
    var renderMode by remember(editingWebsite) {
        mutableStateOf(editingWebsite?.renderMode ?: WebsiteRenderMode.LITE_WEB)
    }
    var isFavorite by remember(editingWebsite) { mutableStateOf(editingWebsite?.isFavorite ?: false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val initialFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        initialFocusRequester.requestFocus()
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White.copy(alpha = 0.9f),
        focusedContainerColor = Color.White.copy(alpha = 0.10f),
        unfocusedContainerColor = Color.White.copy(alpha = 0.06f),
        focusedBorderColor = Color.White.copy(alpha = 0.7f),
        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
        cursorColor = Color.White,
        focusedLabelColor = Color.White,
        unfocusedLabelColor = StreamFlowColors.Muted,
    )
    val dialogShape = RoundedCornerShape(24.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 500.dp, max = 620.dp)
                .clip(dialogShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2B2B32), Color(0xFF17171C)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), dialogShape)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (editingWebsite == null) "Add Website" else "Edit Website",
                style = StreamFlowType.sectionTitle,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Website Name (optional)", fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = textFieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(initialFocusRequester),
            )

            OutlinedTextField(
                value = urlInput,
                onValueChange = {
                    urlInput = it
                    errorMessage = null
                },
                label = { Text("Website URL (auto-prepends https://)", fontSize = 13.sp) },
                placeholder = { Text("cinejoy.pk", color = StreamFlowColors.Muted) },
                singleLine = true,
                isError = errorMessage != null,
                shape = RoundedCornerShape(14.dp),
                colors = textFieldColors,
                modifier = Modifier.fillMaxWidth(),
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage.orEmpty(),
                    color = StreamFlowColors.Danger,
                    fontSize = 13.sp,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Suffixes",
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(QuickUrlSuffixes) { suffix ->
                        TvChipButton(
                            label = suffix,
                            selected = false,
                            onClick = {
                                val trimmed = urlInput.trimEnd()
                                if (!trimmed.endsWith(suffix)) {
                                    urlInput = trimmed + suffix
                                    errorMessage = null
                                }
                            },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Category",
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(WebsiteCategory.entries) { category ->
                        TvChipButton(
                            label = category.label,
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Site Layout (User-Agent)",
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "ua-default") {
                        TvChipButton(
                            label = "Default",
                            selected = preferredUserAgent == null,
                            onClick = { preferredUserAgent = null },
                        )
                    }
                    item(key = "ua-desktop") {
                        TvChipButton(
                            label = "Desktop",
                            selected = preferredUserAgent == UserAgentMode.DESKTOP,
                            onClick = { preferredUserAgent = UserAgentMode.DESKTOP },
                        )
                    }
                    item(key = "ua-mobile") {
                        TvChipButton(
                            label = "Mobile (Lighter)",
                            selected = preferredUserAgent == UserAgentMode.MOBILE,
                            onClick = { preferredUserAgent = UserAgentMode.MOBILE },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Website Mode",
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(WebsiteRenderMode.entries) { mode ->
                        TvChipButton(
                            label = mode.label,
                            selected = renderMode == mode,
                            onClick = { renderMode = mode },
                        )
                    }
                }
            }

            TvChipButton(
                label = if (isFavorite) "★ Pinned to Favorites" else "☆ Add to Favorites",
                selected = isFavorite,
                onClick = { isFavorite = !isFavorite },
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                TvActionButton(
                    label = "Cancel",
                    isPrimary = false,
                    onClick = onDismiss,
                )
                TvActionButton(
                    label = if (editingWebsite == null) "Save Website" else "Save Changes",
                    isPrimary = true,
                    onClick = {
                        when (val result = UrlValidator.validateAndNormalize(urlInput)) {
                            is UrlValidationResult.Valid -> {
                                onSave(
                                    name,
                                    result.normalizedUrl,
                                    selectedCategory,
                                    isFavorite,
                                    preferredUserAgent,
                                    renderMode,
                                )
                            }
                            is UrlValidationResult.Invalid -> {
                                errorMessage = result.reason
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun TvWebsiteActionsDialog(
    website: WebsiteItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val openFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        openFocusRequester.requestFocus()
    }

    val dialogShape = RoundedCornerShape(24.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 500.dp)
                .clip(dialogShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2B2B32), Color(0xFF17171C)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), dialogShape)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = website.name,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = website.url,
                color = StreamFlowColors.Muted,
                fontSize = 13.sp,
            )

            Spacer(modifier = Modifier.height(4.dp))

            TvModalMenuItem(
                label = "Open Website",
                icon = Icons.Filled.OpenInBrowser,
                isHighlighted = true,
                onClick = onOpen,
                modifier = Modifier.focusRequester(openFocusRequester),
            )
            TvModalMenuItem(
                label = if (website.isFavorite) "Remove from Favorites" else "Add to Favorites",
                icon = if (website.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                onClick = onToggleFavorite,
            )
            TvModalMenuItem(
                label = "Edit Website",
                icon = Icons.Filled.Edit,
                onClick = onEdit,
            )
            TvModalMenuItem(
                label = "Remove Website",
                icon = Icons.Filled.Delete,
                isDanger = true,
                onClick = onDelete,
            )
        }
    }
}

@Composable
fun TvConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    isDanger: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        cancelFocusRequester.requestFocus()
    }

    val dialogShape = RoundedCornerShape(24.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 520.dp)
                .clip(dialogShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2B2B32), Color(0xFF17171C)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), dialogShape)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = message,
                color = StreamFlowColors.Muted,
                fontSize = 15.sp,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                TvActionButton(
                    label = "Cancel",
                    isPrimary = false,
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(cancelFocusRequester),
                )
                TvActionButton(
                    label = confirmLabel,
                    isPrimary = !isDanger,
                    isDanger = isDanger,
                    onClick = onConfirm,
                )
            }
        }
    }
}

@Composable
fun TvChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val containerColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color(0xFFF2F2F7)
            selected -> Color.White.copy(alpha = 0.18f)
            else -> Color.White.copy(alpha = 0.07f)
        },
        animationSpec = tween(160),
        label = "chipContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.Black
            selected -> Color.White
            else -> Color.White.copy(alpha = 0.76f)
        },
        animationSpec = tween(160),
        label = "chipContent",
    )
    val borderColor by animateColorAsState(
        targetValue = Color.White.copy(alpha = if (selected) 0.32f else 0.07f),
        animationSpec = tween(160),
        label = "chipBorder",
    )

    Box(
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 20.dp,
                focusedScale = 1.05f,
                ringWidth = 0.dp,
            )
            .clip(shape)
            .background(containerColor)
            .border(1.dp, borderColor, shape)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = contentColor,
            style = StreamFlowType.meta,
            fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun TvActionButton(
    label: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDanger: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val containerColor by animateColorAsState(
        targetValue = when {
            isDanger -> if (isFocused) StreamFlowColors.Danger else StreamFlowColors.Danger.copy(alpha = 0.20f)
            isPrimary -> if (isFocused) Color(0xFFF2F2F7) else Color.White
            isFocused -> Color(0xFFF2F2F7)
            else -> Color.White.copy(alpha = 0.13f)
        },
        animationSpec = tween(160),
        label = "dialogActionContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            isDanger -> Color.White
            isPrimary || isFocused -> Color.Black
            else -> Color.White
        },
        animationSpec = tween(160),
        label = "dialogActionContent",
    )

    Box(
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 24.dp,
                focusedScale = 1.05f,
                ringWidth = 0.dp,
            )
            .clip(shape)
            .background(containerColor)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = contentColor,
            style = StreamFlowType.button,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TvModalMenuItem(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    isDanger: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val containerColor by animateColorAsState(
        targetValue = when {
            isDanger -> if (isFocused) StreamFlowColors.Danger else StreamFlowColors.Danger.copy(alpha = 0.16f)
            isFocused -> Color(0xFFF2F2F7)
            isHighlighted -> Color.White.copy(alpha = 0.12f)
            else -> Color.White.copy(alpha = 0.05f)
        },
        animationSpec = tween(160),
        label = "modalMenuItemContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            isDanger -> Color.White
            isFocused -> Color.Black
            else -> Color.White
        },
        animationSpec = tween(160),
        label = "modalMenuItemContent",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 14.dp,
                focusedScale = 1.02f,
                ringWidth = 0.dp,
            )
            .clip(shape)
            .background(containerColor)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
