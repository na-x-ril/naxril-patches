// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.tiktok.streak

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.naxril.bundle.Logger

/** The reminder's alarm, its notification action, and the events that clear or move an alarm. */
class StreakReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SHOW -> {
                val pending = goAsync()
                onAlarm(context) { pending.finish() }
            }
            ACTION_SEND -> {
                val pending = goAsync()
                try {
                    if (appVisible(context)) {
                        onNotificationSend(context, SOURCE_NOTIFICATION) { pending.finish() }
                    } else {
                        startSendService(context, SOURCE_NOTIFICATION)
                        pending.finish()
                    }
                } catch (error: Throwable) {
                    Logger.warn(error) { "Streak: notification action failed" }
                    pending.finish()
                }
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> onSystemEvent(context)
        }
    }
}
