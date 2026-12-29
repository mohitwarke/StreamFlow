package com.streamflow.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.feature.home.TraktUiState
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun TraktConnectionDialog(
    preferences: BrowserPreferences,
    traktState: TraktUiState,
    onConnect: (clientId: String, clientSecret: String) -> Unit,
    onCancelConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    var clientId by remember { mutableStateOf("") }
    var clientSecret by remember { mutableStateOf("") }
    val deviceCode = traktState.deviceCode

    Dialog(
        onDismissRequest = {
            if (traktState.isPolling) onCancelConnect()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 520.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2B2B32), Color(0xFF17171C)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                .padding(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Trakt",
                    color = StreamFlowColors.OnBackground,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                when {
                    preferences.traktConnected -> {
                        Text(
                            text = if (preferences.traktUsername != null) {
                                "Connected as ${preferences.traktUsername}. Progress from the native player is scrobbled automatically."
                            } else {
                                "Connected. Progress from the native player is scrobbled automatically."
                            },
                            color = StreamFlowColors.Muted,
                            fontSize = 13.sp,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, androidx.compose.ui.Alignment.End),
                        ) {
                            UniversalActionButton(label = "Disconnect", onClick = {
                                onDisconnect()
                                onDismiss()
                            })
                            UniversalActionButton(label = "Close", isPrimary = true, onClick = onDismiss)
                        }
                    }
                    deviceCode != null -> {
                        Text(
                            text = "Open ${deviceCode.verificationUrl} on your phone or computer and enter this code:",
                            color = StreamFlowColors.Muted,
                            fontSize = 13.sp,
                        )
                        Text(
                            text = deviceCode.userCode,
                            color = StreamFlowColors.OnBackground,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 4.sp,
                        )
                        Text(
                            text = if (traktState.isPolling) "Waiting for authorization…" else "Not polling",
                            color = StreamFlowColors.Muted,
                            fontSize = 12.sp,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, androidx.compose.ui.Alignment.End),
                        ) {
                            UniversalActionButton(label = "Cancel", onClick = {
                                onCancelConnect()
                            })
                        }
                    }
                    else -> {
                        Text(
                            text = "Sign in with your own Trakt API app. Create one at trakt.tv/oauth/applications and paste its Client ID and Secret. Credentials stay on this device and are never included in backups.",
                            color = StreamFlowColors.Muted,
                            fontSize = 12.sp,
                        )
                        OutlinedTextField(
                            value = clientId,
                            onValueChange = { clientId = it },
                            label = {
                                Text(if (preferences.hasTraktCredentials) "Client ID (blank = saved)" else "Trakt Client ID")
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = clientSecret,
                            onValueChange = { clientSecret = it },
                            label = {
                                Text(if (preferences.hasTraktCredentials) "Client Secret (blank = saved)" else "Trakt Client Secret")
                            },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        traktState.error?.let { message ->
                            Text(text = message, color = StreamFlowColors.Danger, fontSize = 12.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, androidx.compose.ui.Alignment.End),
                        ) {
                            UniversalActionButton(label = "Cancel", onClick = {
                                onCancelConnect()
                                onDismiss()
                            })
                            UniversalActionButton(
                                label = "Connect Trakt",
                                isPrimary = true,
                                onClick = { onConnect(clientId, clientSecret) },
                            )
                        }
                    }
                }
            }
        }
    }
}
