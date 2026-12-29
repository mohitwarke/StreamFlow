package com.streamflow.app.core.common

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.streamflow.app.MainActivity
import com.streamflow.app.R

/**
 * Lightweight local notification for available app updates (no extra dependencies).
 * Android TV does not surface a notification shade reliably, so TV relies on the
 * automatic in-app popup + Settings badge instead.
 */
object AppUpdateNotifier {
    const val EXTRA_OPEN_UPDATE_DIALOG = "com.streamflow.app.extra.OPEN_UPDATE_DIALOG"
    const val CHANNEL_ID = "streamflow_app_updates"
    private const val NOTIFICATION_ID = 4301
    private const val PERMISSION_REQUEST_CODE = 4302

    @SuppressLint("MissingPermission") // Permission is checked via hasNotificationPermission below.
    fun notifyUpdateAvailable(
        context: Context,
        update: AppUpdateResult.UpdateAvailable,
    ) {
        val appContext = context.applicationContext
        if (detectDeviceFormFactor(appContext) != DeviceFormFactor.MOBILE) return
        if (!hasNotificationPermission(appContext)) return

        ensureChannel(appContext)

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_OPEN_UPDATE_DIALOG, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notes = update.releaseNotes?.trim().orEmpty()
        val body = if (notes.isNotEmpty()) {
            notes.lineSequence().firstOrNull { it.isNotBlank() }?.take(120)
                ?: "Tap to install version ${update.latestVersion}."
        } else {
            "Tap to install version ${update.latestVersion}."
        }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle("StreamFlow v${update.latestVersion} available")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        }
    }

    /** Notifies (mobile) that the update APK finished downloading and is ready to install. */
    @SuppressLint("MissingPermission")
    fun notifyUpdateReady(context: Context, versionName: String) {
        val appContext = context.applicationContext
        if (detectDeviceFormFactor(appContext) != DeviceFormFactor.MOBILE) return
        if (!hasNotificationPermission(appContext)) return
        ensureChannel(appContext)
        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_OPEN_UPDATE_DIALOG, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle("StreamFlow v$versionName update ready")
            .setContentText("Tap to install now or choose Later to install from Settings.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        }
    }

    /** Asks for POST_NOTIFICATIONS once on mobile (Android 13+) when an update popup appears. */
    fun ensureNotificationPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (detectDeviceFormFactor(context.applicationContext) != DeviceFormFactor.MOBILE) return
        if (hasNotificationPermission(context)) return
        val activity = context.findActivity() ?: return
        runCatching {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                PERMISSION_REQUEST_CODE,
            )
        }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "App updates",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notifies when a new StreamFlow release is available"
        }
        manager.createNotificationChannel(channel)
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is android.content.ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}
