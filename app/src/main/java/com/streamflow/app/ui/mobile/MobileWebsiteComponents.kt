package com.streamflow.app.ui.mobile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.ui.components.WebsiteAvatarBadge
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

private val MobileUrlSuffixes = listOf(".com", ".tv", ".pk", ".org", ".net", ".io")

@Composable
fun MobilePillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    danger: Boolean = false,
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(50)
    val bg = when {
        danger -> StreamFlowColors.Danger
        primary -> Color.White
        else -> Color.White.copy(alpha = 0.12f)
    }
    val fg = when {
        danger -> Color.White
        primary -> Color.Black
        else -> Color.White
    }
    Row(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(bg)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            color = fg,
            style = StreamFlowType.meta,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
fun MobileFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    val bgColor by animateColorAsState(
        targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.08f),
        animationSpec = tween(190),
        label = "mobileFilterPillBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) Color.Black else Color.White.copy(alpha = 0.78f),
        animationSpec = tween(190),
        label = "mobileFilterPillText",
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
fun MobileSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = StreamFlowColors.Muted,
            modifier = Modifier.size(18.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = StreamFlowColors.Muted.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Clear search",
                tint = StreamFlowColors.Muted,
                modifier = Modifier
                    .size(18.dp)
                    .tvClickable { onValueChange("") },
            )
        }
    }
}

@Composable
fun MobileWebsiteCard(
    website: WebsiteItem,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    var menuExpanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF24242A), Color(0xFF17171C)),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onOpen,
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            WebsiteAvatarBadge(
                monogram = website.monogram,
                faviconUrl = website.faviconUrl,
                accentColor = Color(website.accentColorHex),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = if (website.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (website.isFavorite) "Remove Favorite" else "Add Favorite",
                        tint = if (website.isFavorite) StreamFlowColors.FavoriteGold else Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(19.dp),
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Website options",
                            tint = Color.White.copy(alpha = 0.55f),
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = Color(0xFF232329),
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open Website", color = Color.White) },
                            onClick = {
                                menuExpanded = false
                                onOpen()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Edit", color = Color.White) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Remove", color = StreamFlowColors.Danger) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = website.name,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.15).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = website.displayHost,
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun MobileContinueWatchingCard(
    item: PlaybackProgress,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF26262D), Color(0xFF18181D)),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onResume,
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Resume",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = item.displayHost,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(26.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Remove from Continue Watching",
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        Text(
            text = item.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (item.remainingMinutes > 0) {
            Text(
                text = "${item.remainingMinutes} min left",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        LinearProgressIndicator(
            progress = { item.progressFraction.coerceIn(0.03f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.16f),
        )
    }
}

@Composable
fun MobileAddEditWebsiteDialog(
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

    val fieldColors = OutlinedTextFieldDefaults.colors(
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
    val dialogShape = RoundedCornerShape(26.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(dialogShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2B2B32), Color(0xFF16161B)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), dialogShape)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (editingWebsite == null) "Add Website" else "Edit Website",
                style = StreamFlowType.sectionTitleMobile,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Website Name (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = urlInput,
                onValueChange = {
                    urlInput = it
                    errorMessage = null
                },
                label = { Text("Website URL (auto https://)") },
                placeholder = { Text("cinejoy.pk") },
                singleLine = true,
                isError = errorMessage != null,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                supportingText = errorMessage?.let { msg ->
                    { Text(msg, color = StreamFlowColors.Danger) }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(MobileUrlSuffixes) { suffix ->
                    MobileFilterPill(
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

            Text("Category", color = Color.White.copy(alpha = 0.48f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(WebsiteCategory.entries) { category ->
                    MobileFilterPill(
                        label = category.label,
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                    )
                }
            }

            Text("Site Layout (User-Agent)", color = Color.White.copy(alpha = 0.48f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                item(key = "ua-default") {
                    MobileFilterPill(
                        label = "Default",
                        selected = preferredUserAgent == null,
                        onClick = { preferredUserAgent = null },
                    )
                }
                item(key = "ua-desktop") {
                    MobileFilterPill(
                        label = "Desktop",
                        selected = preferredUserAgent == UserAgentMode.DESKTOP,
                        onClick = { preferredUserAgent = UserAgentMode.DESKTOP },
                    )
                }
                item(key = "ua-mobile") {
                    MobileFilterPill(
                        label = "Mobile",
                        selected = preferredUserAgent == UserAgentMode.MOBILE,
                        onClick = { preferredUserAgent = UserAgentMode.MOBILE },
                    )
                }
            }

            Text("Website Mode", color = Color.White.copy(alpha = 0.48f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(WebsiteRenderMode.entries) { mode ->
                    MobileFilterPill(
                        label = mode.label,
                        selected = renderMode == mode,
                        onClick = { renderMode = mode },
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Pin to Favorites", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Switch(
                    checked = isFavorite,
                    onCheckedChange = { isFavorite = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = StreamFlowColors.Primary,
                        uncheckedThumbColor = Color.White.copy(alpha = 0.8f),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                        uncheckedBorderColor = Color.Transparent,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                MobilePillButton(
                    label = "Cancel",
                    onClick = onDismiss,
                )
                MobilePillButton(
                    label = if (editingWebsite == null) "Save" else "Update",
                    primary = true,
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
fun MobileConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dialogShape = RoundedCornerShape(26.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clip(dialogShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2B2B32), Color(0xFF16161B)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), dialogShape)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
            )
            Text(
                text = message,
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                MobilePillButton(
                    label = "Cancel",
                    onClick = onDismiss,
                )
                MobilePillButton(
                    label = confirmLabel,
                    danger = true,
                    onClick = onConfirm,
                )
            }
        }
    }
}
