package com.streamflow.app.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.ui.theme.StreamFlowColors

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
        focusedTextColor = StreamFlowColors.OnBackground,
        unfocusedTextColor = StreamFlowColors.OnSurface,
        focusedContainerColor = StreamFlowColors.Background,
        unfocusedContainerColor = StreamFlowColors.Background,
        focusedBorderColor = StreamFlowColors.FocusBorder,
        unfocusedBorderColor = StreamFlowColors.CardBorder,
        cursorColor = StreamFlowColors.Primary,
        focusedLabelColor = StreamFlowColors.Primary,
        unfocusedLabelColor = StreamFlowColors.Muted,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 500.dp, max = 620.dp)
                .background(StreamFlowColors.Surface, RoundedCornerShape(18.dp))
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (editingWebsite == null) "Add Website" else "Edit Website",
                color = StreamFlowColors.OnBackground,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Website Name (optional)", fontSize = 13.sp) },
                singleLine = true,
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 500.dp)
                .background(StreamFlowColors.Surface, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = website.name,
                color = StreamFlowColors.OnBackground,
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 520.dp)
                .background(StreamFlowColors.Surface, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = title,
                color = StreamFlowColors.OnBackground,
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
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.14f) else StreamFlowColors.Surface,
            focusedContainerColor = Color.White,
            contentColor = if (selected) StreamFlowColors.OnBackground else StreamFlowColors.OnSurface,
            focusedContentColor = Color.Black,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    1.dp,
                    if (selected) Color.White.copy(alpha = 0.35f) else StreamFlowColors.CardBorder,
                ),
                shape = RoundedCornerShape(10.dp),
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = RoundedCornerShape(10.dp),
            ),
        ),
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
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
    val containerColor = when {
        isDanger -> StreamFlowColors.DangerSurface
        isPrimary -> StreamFlowColors.Primary
        else -> StreamFlowColors.SurfaceVariant
    }
    val focusedContainerColor = if (isDanger) StreamFlowColors.Danger else Color.White
    val contentColor = when {
        isDanger -> StreamFlowColors.Danger
        isPrimary -> StreamFlowColors.OnPrimary
        else -> StreamFlowColors.OnBackground
    }
    val focusedContentColor = if (isDanger) Color.White else Color.Black

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            focusedContainerColor = focusedContainerColor,
            contentColor = contentColor,
            focusedContentColor = focusedContentColor,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    1.dp,
                    if (isDanger) StreamFlowColors.Danger.copy(alpha = 0.5f) else Color.Transparent,
                ),
                shape = RoundedCornerShape(10.dp),
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = RoundedCornerShape(10.dp),
            ),
        ),
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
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
    val containerColor: Color = when {
        isDanger -> StreamFlowColors.DangerSurface
        isHighlighted -> Color.White.copy(alpha = 0.12f)
        else -> StreamFlowColors.Surface
    }
    val focusedContainerColor: Color = if (isDanger) StreamFlowColors.Danger else Color.White
    val contentColor: Color = if (isDanger) StreamFlowColors.Danger else StreamFlowColors.OnBackground
    val focusedContentColor: Color = if (isDanger) Color.White else Color.Black

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            focusedContainerColor = focusedContainerColor,
            contentColor = contentColor,
            focusedContentColor = focusedContentColor,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = RoundedCornerShape(12.dp),
            ),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Text(
                text = label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
