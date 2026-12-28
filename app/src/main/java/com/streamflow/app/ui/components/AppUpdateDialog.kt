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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.streamflow.app.core.common.AppUpdateInstaller
import com.streamflow.app.core.common.AppUpdateResult
import com.streamflow.app.ui.theme.StreamFlowColors
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun AppUpdateDialog(
    update: AppUpdateResult.UpdateAvailable,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primaryFocus = remember { FocusRequester() }
    val shape = RoundedCornerShape(22.dp)
    val apkUrl = update.apkDownloadUrl

    var downloadState by remember { mutableStateOf<AppUpdateDownloadState>(AppUpdateDownloadState.Idle) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var permissionHint by remember { mutableStateOf(false) }

    val startDownload: () -> Unit = {
        val target = apkUrl
        if (target != null && downloadJob?.isActive != true) {
            permissionHint = false
            downloadJob = scope.launch {
                AppUpdateInstaller.downloadApk(context.applicationContext, target).collect { state ->
                    downloadState = state
                    if (state is AppUpdateDownloadState.ReadyToInstall) {
                        val started = AppUpdateInstaller.launchInstaller(context, state.apkFile)
                        permissionHint = !started
                    }
                }
            }
        }
    }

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

    val cancelAndDismiss: () -> Unit = {
        downloadJob?.cancel()
        downloadJob = null
        onDismiss()
    }

    LaunchedEffect(Unit) {
        runCatching { primaryFocus.requestFocus() }
        runCatching { com.streamflow.app.core.common.AppUpdateNotifier.ensureNotificationPermission(context) }
    }

    Dialog(
        onDismissRequest = cancelAndDismiss,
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

            when (val state = downloadState) {
                is AppUpdateDownloadState.Downloading -> {
                    val progress = state.progress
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
                            text = "Downloading… ${formatMb(state.downloadedBytes)} / ${formatMb(state.totalBytes)} ($percent%)",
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
                            text = "Downloading… ${formatMb(state.downloadedBytes)}",
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 13.sp,
                        )
                    }
                }
                is AppUpdateDownloadState.ReadyToInstall -> {
                    Text(
                        text = if (permissionHint) {
                            "Allow 'Install unknown apps' for StreamFlow, then tap Install APK."
                        } else {
                            "Download complete! Opening installer…"
                        },
                        color = Color(0xFF30D158),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                is AppUpdateDownloadState.Error -> {
                    Text(
                        text = state.message,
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
                when (val state = downloadState) {
                    is AppUpdateDownloadState.Downloading -> {
                        UniversalActionButton(
                            label = "Cancel",
                            isPrimary = false,
                            onClick = {
                                downloadJob?.cancel()
                                downloadJob = null
                                downloadState = AppUpdateDownloadState.Idle
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(primaryFocus),
                        )
                    }
                    is AppUpdateDownloadState.ReadyToInstall -> {
                        UniversalActionButton(
                            label = "Install APK",
                            isPrimary = true,
                            onClick = {
                                val started = AppUpdateInstaller.launchInstaller(context, state.apkFile)
                                permissionHint = !started
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(primaryFocus),
                        )
                        UniversalActionButton(
                            label = "Close",
                            onClick = cancelAndDismiss,
                        )
                    }
                    is AppUpdateDownloadState.Error -> {
                        UniversalActionButton(
                            label = if (apkUrl != null) "Retry" else "Open Release",
                            isPrimary = true,
                            onClick = if (apkUrl != null) startDownload else openInBrowser,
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
                            label = if (apkUrl != null) "Download & Install" else "Open Release",
                            isPrimary = true,
                            onClick = if (apkUrl != null) startDownload else openInBrowser,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(primaryFocus),
                        )
                        UniversalActionButton(
                            label = "Later",
                            onClick = cancelAndDismiss,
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
