package com.streamflow.app.ui.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.ui.components.WebsiteAvatarBadge
import com.streamflow.app.ui.theme.StreamFlowColors

private val MobileUrlSuffixes = listOf(".com", ".tv", ".pk", ".org", ".net", ".io")

@Composable
fun MobileWebsiteCard(
    website: WebsiteItem,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = StreamFlowColors.Surface),
        border = BorderStroke(1.dp, StreamFlowColors.CardBorder.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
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
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = if (website.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = if (website.isFavorite) "Remove Favorite" else "Add Favorite",
                            tint = if (website.isFavorite) StreamFlowColors.FavoriteGold else StreamFlowColors.Muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "Website options",
                                tint = StreamFlowColors.Muted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Open Website") },
                                onClick = {
                                    menuExpanded = false
                                    onOpen()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Edit") },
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
                    color = StreamFlowColors.OnBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = website.displayHost,
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
    Card(
        modifier = modifier.clickable(onClick = onResume),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = StreamFlowColors.Surface),
        border = BorderStroke(1.dp, StreamFlowColors.CardBorder.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Resume",
                        tint = StreamFlowColors.Primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = item.displayHost,
                        color = StreamFlowColors.Muted,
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
                        tint = StreamFlowColors.Muted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Text(
                text = item.title,
                color = StreamFlowColors.OnBackground,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (item.remainingMinutes > 0) {
                Text(
                    text = "${item.remainingMinutes} min left",
                    color = StreamFlowColors.Primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            LinearProgressIndicator(
                progress = { item.progressFraction.coerceIn(0.03f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.16f),
            )
        }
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StreamFlowColors.Surface,
        title = {
            Text(
                text = if (editingWebsite == null) "Add Website" else "Edit Website",
                color = StreamFlowColors.OnBackground,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Website Name (optional)") },
                    singleLine = true,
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
                    supportingText = errorMessage?.let { msg ->
                        { Text(msg, color = StreamFlowColors.Danger) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MobileUrlSuffixes) { suffix ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                val trimmed = urlInput.trimEnd()
                                if (!trimmed.endsWith(suffix)) {
                                    urlInput = trimmed + suffix
                                    errorMessage = null
                                }
                            },
                            label = { Text(suffix) },
                        )
                    }
                }

                Text("Category", color = StreamFlowColors.Muted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(WebsiteCategory.entries) { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category.label) },
                        )
                    }
                }

                Text("Site Layout (User-Agent)", color = StreamFlowColors.Muted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item(key = "ua-default") {
                        FilterChip(
                            selected = preferredUserAgent == null,
                            onClick = { preferredUserAgent = null },
                            label = { Text("Default") },
                        )
                    }
                    item(key = "ua-desktop") {
                        FilterChip(
                            selected = preferredUserAgent == UserAgentMode.DESKTOP,
                            onClick = { preferredUserAgent = UserAgentMode.DESKTOP },
                            label = { Text("Desktop") },
                        )
                    }
                    item(key = "ua-mobile") {
                        FilterChip(
                            selected = preferredUserAgent == UserAgentMode.MOBILE,
                            onClick = { preferredUserAgent = UserAgentMode.MOBILE },
                            label = { Text("Mobile") },
                        )
                    }
                }

                Text("Website Mode", color = StreamFlowColors.Muted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(WebsiteRenderMode.entries) { mode ->
                        FilterChip(
                            selected = renderMode == mode,
                            onClick = { renderMode = mode },
                            label = { Text(mode.label) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Pin to Favorites", color = StreamFlowColors.OnSurface)
                    Switch(checked = isFavorite, onCheckedChange = { isFavorite = it })
                }
            }
        },
        confirmButton = {
            Button(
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
            ) {
                Text(if (editingWebsite == null) "Save" else "Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
fun MobileConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StreamFlowColors.Surface,
        title = { Text(title, color = StreamFlowColors.OnBackground) },
        text = { Text(message, color = StreamFlowColors.Muted) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StreamFlowColors.Danger,
                    contentColor = StreamFlowColors.OnPrimary,
                ),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
