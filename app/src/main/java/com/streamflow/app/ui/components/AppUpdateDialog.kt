package com.streamflow.app.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import com.streamflow.app.core.common.AppUpdateResult
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun AppUpdateDialog(
    update: AppUpdateResult.UpdateAvailable,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val primaryFocus = remember { FocusRequester() }
    val shape = RoundedCornerShape(22.dp)
    val targetUrl = update.apkDownloadUrl ?: update.releaseUrl

    LaunchedEffect(Unit) {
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                UniversalActionButton(
                    label = if (update.apkDownloadUrl != null) "Download APK" else "Open Release",
                    isPrimary = true,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, targetUrl.toUri()).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                            )
                        }
                        onDismiss()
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
        }
    }
}
