package com.streamflow.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.streamflow.app.core.common.AppUpdateNotifier
import com.streamflow.app.core.common.AppUpdateResult
import com.streamflow.app.feature.home.StreamFlowViewModel

/**
 * Wiring for automatic update checks:
 * - checks on foreground resume (throttled inside the ViewModel)
 * - posts a local notification when the app is backgrounded with a known update (mobile)
 * - opens the update popup when the notification is tapped
 */
@Composable
fun AppUpdateEffects(
    viewModel: StreamFlowViewModel,
    availableUpdate: AppUpdateResult.UpdateAvailable?,
    dialogRequestSignal: Int = 0,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestUpdate by rememberUpdatedState(availableUpdate)

    LaunchedEffect(dialogRequestSignal) {
        if (dialogRequestSignal > 0) {
            viewModel.openUpdateDialogFromNotification()
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.checkForAppUpdateAutomatically()
                Lifecycle.Event.ON_STOP -> {
                    latestUpdate?.let { update ->
                        AppUpdateNotifier.notifyUpdateAvailable(context, update)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}
