// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("StreakNotifier")

package app.naxril.tiktok.streak

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import app.naxril.bundle.Logger
import app.naxril.bundle.identifier
import app.naxril.tiktok.settings.TikTokStrings

internal const val CHANNEL_STREAK = "naxril_streak"
internal const val CHANNEL_SEND = "naxril_streak_send"
internal const val ACTION_SHOW = "app.naxril.tiktok.streak.SHOW"
internal const val ACTION_SEND = "app.naxril.tiktok.streak.SEND"
private const val NOTIFICATION_ID = 0x5354
internal const val NOTIFICATION_ID_SEND = 0x5358

/** Whether TikTok may post the reminder channel. */
internal fun notificationsEnabled(context: Context): Boolean {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        ?: return false
    if (Build.VERSION.SDK_INT >= 24 && !manager.areNotificationsEnabled()) return false
    if (Build.VERSION.SDK_INT >= 26) {
        val channel = manager.getNotificationChannel(CHANNEL_STREAK)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) return false
    }
    return true
}

/** Posts the reminder, returning false when Android will not show it. */
internal fun showReminder(context: Context, failed: Boolean = false): Boolean {
    if (!notificationsEnabled(context)) return false
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        ?: return false
    return try {
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_STREAK,
                    TikTokStrings.streakNotificationChannel,
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = TikTokStrings.streakNotificationChannelDescription
                }
            )
        }

        val icon = smallIcon(context)
        val text =
            if (failed) TikTokStrings.streakNotificationFailed
            else TikTokStrings.streakNotificationText
        val send = sendPendingIntent(context)
        val builder =
            if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL_STREAK)
            else @Suppress("DEPRECATION") Notification.Builder(context)
        builder
            .setSmallIcon(icon)
            .setContentTitle(TikTokStrings.streakNotificationTitle)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setPriority(Notification.PRIORITY_DEFAULT)
            .setContentIntent(send)
            .addAction(
                Notification.Action.Builder(
                    icon,
                    TikTokStrings.streakNotificationSend,
                    send,
                ).build()
            )
        openPendingIntent(context)?.let { open ->
            builder.addAction(
                Notification.Action.Builder(
                    icon,
                    TikTokStrings.streakNotificationOpen,
                    open,
                ).build()
            )
        }
        manager.notify(NOTIFICATION_ID, builder.build())
        true
    } catch (error: Throwable) {
        Logger.warn(error) { "Streak: notification unavailable" }
        false
    }
}

/** Foreground notification while a send started from the reminder runs after TikTok was closed. */
internal fun sendingNotification(context: Context): Notification {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    if (Build.VERSION.SDK_INT >= 26) {
        manager?.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SEND,
                TikTokStrings.streakNotificationChannel,
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = TikTokStrings.streakNotificationChannelDescription
            }
        )
    }
    val builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL_SEND)
        else @Suppress("DEPRECATION") Notification.Builder(context)
    return builder
        .setSmallIcon(smallIcon(context))
        .setContentTitle(TikTokStrings.streakNotificationSendingTitle)
        .setContentText(TikTokStrings.streakNotificationSendingText)
        .setOnlyAlertOnce(true)
        .setOngoing(true)
        .setCategory(Notification.CATEGORY_SERVICE)
        .build()
}

internal fun cancelReminder(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    manager?.cancel(NOTIFICATION_ID)
}

/** Drops a foreground notification left behind when a send process was killed. */
internal fun cancelSendingNotification(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    manager?.cancel(NOTIFICATION_ID_SEND)
}

internal fun sendPendingIntent(context: Context): PendingIntent {
    val intent = Intent(context, StreakReceiver::class.java).setAction(ACTION_SEND)
    return PendingIntent.getBroadcast(
        context,
        0x5355,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

internal fun showPendingIntent(context: Context): PendingIntent {
    val intent = Intent(context, StreakReceiver::class.java).setAction(ACTION_SHOW)
    return PendingIntent.getBroadcast(
        context,
        0x5356,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** The tap target of the system alarm-clock icon shown for the daily alarm. */
internal fun clockPendingIntent(context: Context): PendingIntent? {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return PendingIntent.getActivity(
        context,
        0x5359,
        launch,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Opens TikTok so the visible-app send path can run when a background start is refused. */
internal fun openTikTok(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(launch)
    } catch (error: Throwable) {
        Logger.warn(error) { "Streak: could not open TikTok to send" }
    }
}

private fun openPendingIntent(context: Context): PendingIntent? {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
    return PendingIntent.getActivity(
        context,
        0x5357,
        launch,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

private fun smallIcon(context: Context): Int =
    context.identifier("status_icon", "drawable").takeIf { it != 0 }
        ?: context.identifier("icon", "drawable").takeIf { it != 0 }
        ?: context.applicationInfo.icon.takeIf { it != 0 }
        ?: android.R.drawable.ic_dialog_info
