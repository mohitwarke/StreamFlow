package com.streamflow.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.streamflow.app.browser.InstalledVideoPlayer
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun ExternalPlayerPickerDialog(
    players: List<InstalledVideoPlayer>,
    onSelectPlayer: (InstalledVideoPlayer?) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 460.dp)
                .padding(horizontal = 16.dp)
                .background(StreamFlowColors.Surface, RoundedCornerShape(16.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Open Stream With",
                color = StreamFlowColors.OnBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Tip: Use StreamFlow's Native Player (▶) for sites that require browser cookies.",
                color = StreamFlowColors.Muted,
                fontSize = 12.sp,
            )

            players.forEachIndexed { index, player ->
                UniversalDialogRow(
                    title = player.label,
                    subtitle = player.packageName,
                    onClick = { onSelectPlayer(player) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                )
            }

            UniversalDialogRow(
                title = "Other Video App (System Chooser)",
                onClick = { onSelectPlayer(null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (players.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier),
            )
        }
    }
}
