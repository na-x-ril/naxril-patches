// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.tiktok.streak

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import app.naxril.bundle.Logger

internal const val SOURCE_ALARM = "alarm"
internal const val SOURCE_NOTIFICATION = "notification"
private const val EXTRA_SOURCE = "source"

/**
 * Keeps the process alive while a send started from the reminder runs after TikTok was closed. The
 * send needs tens of seconds to start messaging, so the receiver's short broadcast window and a
 * plain worker are not enough.
 */
class StreakSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val source = intent?.getStringExtra(EXTRA_SOURCE) ?: SOURCE_NOTIFICATION
        val notification = sendingNotification(applicationContext)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID_SEND,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                @Suppress("DEPRECATION")
                startForeground(NOTIFICATION_ID_SEND, notification)
            }
        } catch (error: Throwable) {
            Logger.warn(error) { "Streak: foreground send unavailable" }
        }
        onNotificationSend(applicationContext, source) {
            clearSendingNotification()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        clearSendingNotification()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun clearSendingNotification() = stopForeground(true)
}

/** Starts the send service, returning false when Android refuses a foreground start. */
internal fun startSendService(context: Context, source: String = SOURCE_NOTIFICATION): Boolean =
    try {
        val intent =
            Intent(context, StreakSendService::class.java).putExtra(EXTRA_SOURCE, source)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
        true
    } catch (error: Throwable) {
        Logger.warn(error) { "Streak: send service unavailable" }
        openTikTok(context)
        false
    }
