package com.streamflow.app.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.streamflow.app.core.common.AppUpdateDownloadState
import com.streamflow.app.core.common.AppUpdateResult
import com.streamflow.app.ui.theme.StreamFlowColors
import java.util.Locale

@Composable
fun AppUpdateDialog(
    update: AppUpdateResult.UpdateAvailable,
    downloadState: AppUpdateDownloadState,
    onDownload: () -> Unit,
    onHide: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val primaryFocus = remember { FocusRequester() }
    val shape = RoundedCornerShape(22.dp)
    val apkUrl = update.apkDownloadUrl

    var permissionHint by remember { mutableStateOf(false) }

    val openInBrowser: () -> Unit = {
        val fallbackUrl = apkUrl ?: update.releaseUrl
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, fallbackUrl.toUri()).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
        onDismiss()
    }

    LaunchedEffect(Unit) {
        runCatching { com.streamflow.app.core.common.AppUpdateNotifier.ensureNotificationPermission(context) }
    }

    LaunchedEffect(downloadState::class) {
        runCatching { primaryFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 300.dp, max = 460.dp)
                .padding(horizontal = 16.dp)
                .clip(shape)
                .background(Color(0xFF18181E).copy(alpha = 0.98f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Update Available",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "v${update.currentVersion}  →  v${update.latestVersion}",
                color = StreamFlowColors.Primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )

            when (downloadState) {
                is AppUpdateDownloadState.Downloading -> {
                    val progress = downloadState.progress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            color = StreamFlowColors.Primary,
                            trackColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                        val percent = (progress * 100f).toInt()
                        Text(
                            text = "Downloading… ${formatMb(downloadState.downloadedBytes)} / ${formatMb(downloadState.totalBytes)} ($percent%)",
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 13.sp,
                        )
                    } else {
                        LinearProgressIndicator(
                            color = StreamFlowColors.Primary,
                            trackColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                        Text(
                            text = "Downloading… ${formatMb(downloadState.downloadedBytes)}",
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 13.sp,
                        )
                    }
                    Text(
                        text = "You can hide this dialog — the download continues in the background.",
                        color = StreamFlowColors.Muted,
                        fontSize = 12.sp,
                    )
                }
                is AppUpdateDownloadState.ReadyToInstall -> {
                    Text(
                        text = if (permissionHint) {
                            "Allow 'Install unknown apps' for StreamFlow, then tap Install APK."
                        } else {
                            "Download complete and verified. Install now, or choose Later to install from Settings."
                        },
                        color = if (permissionHint) StreamFlowColors.Primary else Color(0xFF30D158),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                is AppUpdateDownloadState.Error -> {
                    Text(
                        text = downloadState.message,
                        color = StreamFlowColors.Danger,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                AppUpdateDownloadState.Idle -> {
                    if (!update.releaseNotes.isNullOrBlank()) {
                        Text(
                            text = update.releaseNotes,
                            color = StreamFlowColors.Muted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState()),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (downloadState) {
                    is AppUpdateDownloadState.Downloading -> {
                        UniversalActionButton(
                            label = "Hide",
                            isPrimary = true,
                            onClick = onHide,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(primaryFocus),
                        )
                        UniversalActionButton(
                            label = "Cancel",
                            onClick = onCancelDownload,
                        )
                    }
                    is AppUpdateDownloadState.ReadyToInstall -> {
                        UniversalActionButton(
                            label = "Install APK",
                            isPrimary = true,
                            onClick = {
                                val started = onInstall()
                                permissionHint = !started
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(primaryFocus),
                        )
                        UniversalActionButton(
                            label = "Later",
                            onClick = onDismiss,
                        )
                    }
                    is AppUpdateDownloadState.Error -> {
                        UniversalActionButton(
                            label = if (apkUrl != null) "Retry" else "Open Release",
                            isPrimary = true,
                            onClick = if (apkUrl != null) onDownload else openInBrowser,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(primaryFocus),
                        )
                        UniversalActionButton(
                            label = "Browser",
                            onClick = openInBrowser,
                        )
                    }
                    AppUpdateDownloadState.Idle -> {
                        UniversalActionButton(
                            label = if (apkUrl != null) "Download" else "Open Release",
                            isPrimary = true,
                            onClick = if (apkUrl != null) onDownload else openInBrowser,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(primaryFocus),
                        )
                        UniversalActionButton(
                            label = "Later",
                            onClick = onDismiss,
                        )
                    }
                }
            }
        }
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
