// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The send path and scheduling rules follow HushFeed's AutoStreak.java,
// Copyright 2026 Hushfeed contributors, GPL-3.0.

@file:JvmName("StreakReminder")

package app.naxril.tiktok.streak

import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.provider.Settings
import android.text.format.DateFormat
import android.view.ViewGroup
import android.widget.Button
import app.naxril.bundle.Logger
import app.naxril.bundle.ReseamPatches
import app.naxril.bundle.postToMainThread
import app.naxril.bundle.showToast
import app.naxril.tiktok.settings.StreakSettings
import app.naxril.tiktok.settings.TikTokStrings
import app.reseam.runtime.Export
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private const val RECEIVER = "app.naxril.tiktok.streak.StreakReceiver"
private const val DEFAULT_MESSAGE = "🔥"
private const val DEFAULT_MINUTE = 12 * 60
private const val SEND_BUDGET_MILLIS = 45_000L
private const val OPEN_BUDGET_MILLIS = 60_000L
private const val WARM_UP_MILLIS = 10_000L
private const val COLD_PROCESS_MILLIS = 30_000L
private const val CATCH_UP_MILLIS = 12 * 60 * 60 * 1000L
private const val ALARM_IN_FLIGHT_MILLIS = 2 * 60 * 1000L

private const val DELIVERY_AUTO_OPEN = "auto_open"
private const val DELIVERY_AUTO_FULL = "auto_full"
private const val DELIVERY_MANUAL = "manual"

private fun delivery(): String = StreakSettings.streakDelivery.value

private data class SendResult(val message: String, val allSent: Boolean)

private val sending = AtomicBoolean()
@Volatile private var processStartedAt = 0L

private fun isColdProcess(): Boolean {
    val started = processStartedAt
    return started == 0L || SystemClock.elapsedRealtime() - started < COLD_PROCESS_MILLIS
}

/** Puts the alarm back after TikTok starts, and catches a reminder missed while it was closed. */
@Export
fun onAppEntry(context: Context) {
    val app = context.applicationContext
    if (processStartedAt == 0L) processStartedAt = SystemClock.elapsedRealtime()
    postToMainThread { onAppEntryNow(app) }
}

private fun onAppEntryNow(context: Context) {
    cancelSendingNotification(context)
    val enabled = StreakSettings.streakReminder.value
    val missed = if (enabled) missedAlarm(context, CATCH_UP_MILLIS) else null
    reconcile(context)
    if (!enabled || missed == null) return
    val handles = recipients()
    if (handles.isEmpty() || allSent(context, handles)) return
    if (delivery() == DELIVERY_AUTO_FULL) {
        if (autoAttemptedToday(context)) return
        if (System.currentTimeMillis() - missed < ALARM_IN_FLIGHT_MILLIS) return
        markAutoAttempted(context)
        startSend(
            context,
            requireEnabled = true,
            fromNotification = false,
            force = false,
            showToast = false,
            remindOnFailure = true,
        )
        return
    }
    if (notifiedToday(context)) return
    if (showReminder(context)) markNotified(context)
}

/** Runs when an activity comes to the front. Sends automatically only here, with the app open. */
@Export
fun onAppVisible(activity: Activity) {
    val context = activity.applicationContext
    if (
        !StreakSettings.streakReminder.value ||
            delivery() == DELIVERY_MANUAL ||
            delivery() == DELIVERY_AUTO_FULL
    ) return
    val handles = recipients()
    if (handles.isEmpty() || allSent(context, handles)) return
    if (missedAlarm(context, CATCH_UP_MILLIS) == null) return
    startSend(
        context,
        requireEnabled = true,
        fromNotification = false,
        force = false,
        showToast = false,
        remindOnFailure = true,
    )
}

internal fun appVisible(context: Context): Boolean {
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
    val info = ActivityManager.RunningAppProcessInfo()
    ActivityManager.getMyMemoryState(info)
    return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
}

/** Re-arms or clears the reminder after the user changes a setting. */
@Export
fun settingsChanged(activity: Activity) {
    val context = activity.applicationContext
    if (!StreakSettings.streakReminder.value) cancelReminder(context)
    reconcile(context)
    if (StreakSettings.streakReminder.value && !notificationsEnabled(context)) {
        context.showToast(TikTokStrings.streakStatusNotificationsOff)
    }
}

/** The reminder time moved: let the new slot take a fresh auto attempt today. */
@Export
fun timeChanged(activity: Activity) {
    val context = activity.applicationContext
    clearAutoAttempt(context)
    settingsChanged(activity)
    context.showToast(
        String.format(
            Locale.getDefault(),
            TikTokStrings.streakToastTimeRemaining,
            durationText(remainingUntilReminder()),
        )
    )
}

@Export
fun messageTypeChanged(activity: Activity) {
    val context = activity.applicationContext
    if (stickerMode() && !hasSticker(context)) {
        context.showToast(TikTokStrings.streakStickerMissing)
    }
}

@Export
fun resetState(activity: Activity) {
    val context = activity.applicationContext
    clearSent(context)
    cancelReminder(context)
    reconcile(context)
    context.showToast(TikTokStrings.streakResetDone)
}

/** From the Send now row: the same send the notification action runs. */
@Export
fun sendNow(activity: Activity) {
    startSend(
        activity.applicationContext,
        requireEnabled = false,
        fromNotification = false,
        force = true,
    )
}

/** From the notification action. The receiver keeps its process alive until [done] runs. */
internal fun onNotificationSend(context: Context, done: () -> Unit) =
    onNotificationSend(context, SOURCE_NOTIFICATION, done)

/** From the notification action or the daily alarm, with the process held by a foreground service. */
internal fun onNotificationSend(context: Context, source: String, done: () -> Unit) {
    if (!StreakSettings.streakReminder.value) {
        cancelReminder(context)
        done()
        return
    }
    Log.e("StreakAuto", "send source=$source mode=${delivery()}")
    startSend(
        context,
        requireEnabled = true,
        fromNotification = true,
        force = false,
        done = done,
    )
}

/** From the alarm: send by mode, then arm the next day's alarm. */
internal fun onAlarm(context: Context, done: () -> Unit = {}) {
    if (!StreakSettings.streakReminder.value) {
        reconcile(context)
        done()
        return
    }
    val minute = minuteOfDay(StreakSettings.streakTime.value) ?: DEFAULT_MINUTE
    schedule(context, nextTrigger(System.currentTimeMillis() + 60_000L, minute))
    val handles = recipients()
    val visible = appVisible(context)
    val mode = delivery()
    val attempted = autoAttemptedToday(context)
    Log.e("StreakAuto", "alarm handles=${handles.size} visible=$visible mode=$mode attempted=$attempted")
    if (handles.isEmpty() || allSent(context, handles)) {
        cancelReminder(context)
        done()
        return
    }
    if (mode == DELIVERY_AUTO_FULL && !attempted) {
        markAutoAttempted(context)
        if (visible) {
            startSend(
                context,
                requireEnabled = true,
                fromNotification = false,
                force = false,
                showToast = false,
                remindOnFailure = true,
                done = done,
            )
        } else {
            startSendService(context, SOURCE_ALARM)
            done()
        }
        return
    }
    if (mode == DELIVERY_AUTO_FULL) {
        done()
        return
    }
    if (mode != DELIVERY_MANUAL && !attempted && visible) {
        startSend(
            context,
            requireEnabled = true,
            fromNotification = false,
            force = false,
            showToast = false,
            remindOnFailure = true,
            done = done,
        )
        return
    }
    if (notifiedToday(context)) {
        done()
        return
    }
    if (showReminder(context)) markNotified(context)
    done()
}

/** After a reboot, an update, or a clock change. */
internal fun onSystemEvent(context: Context) {
    reconcile(context)
}

/** The line under the toggle. Null leaves the declared summary in place. */
@Export
fun status(context: Context): String? {
    if (!StreakSettings.streakReminder.value) return null
    val handles = recipients()
    if (handles.isEmpty()) return TikTokStrings.streakStatusNoRecipients
    if (stickerMode() && !hasSticker(context)) return TikTokStrings.streakStickerMissing
    if (!notificationsEnabled(context)) return TikTokStrings.streakStatusNotificationsOff
    if (allSent(context, handles)) return TikTokStrings.streakStatusSent
    return TikTokStrings.streakStatusReady
}

/** Checks the HH:mm field before Reseam stores it. */
@Export
fun problemWithTime(value: String): String? =
    if (minuteOfDay(value) == null) TikTokStrings.streakValidationTime else null

/** The stored time as HH:mm, for the picker row's summary. */
@Export
fun timeText(): String = formatMinute(minuteOfDay(StreakSettings.streakTime.value) ?: DEFAULT_MINUTE)

/** The Android time picker, writing the 24-hour HH:mm the settings store. */
@Export
fun pickTime(activity: Activity) {
    val minute = minuteOfDay(StreakSettings.streakTime.value) ?: DEFAULT_MINUTE
    val listener =
        TimePickerDialog.OnTimeSetListener { _, hour, chosenMinute ->
            StreakSettings.streakTime.value = formatMinute(hour * 60 + chosenMinute)
            timeChanged(activity)
        }
    val is24Hour = DateFormat.is24HourFormat(activity)
    val theme =
        if (reseamDark(activity)) {
            android.R.style.Theme_Material_Dialog_Alert
        } else {
            android.R.style.Theme_Material_Light_Dialog_Alert
        }
    val dialog = TimePickerDialog(activity, theme, listener, minute / 60, minute % 60, is24Hour)
    dialog.setOnShowListener {
        val metrics = activity.resources.displayMetrics
        val preferred = (320f * metrics.density).toInt()
        val maximum = (metrics.widthPixels * 0.86f).toInt()
        dialog.window?.setLayout(minOf(preferred, maximum), ViewGroup.LayoutParams.WRAP_CONTENT)
        styleButtons(dialog, activity)
        spaceButtonBar(dialog, activity)
    }
    dialog.show()
}

/** Rounds and letterstyles the two platform dialog buttons in the current Reseam colors. */
private fun styleButtons(dialog: AlertDialog, activity: Activity) {
    val ui = runCatching { ReseamPatches.bundle().ui(activity) }.getOrNull()
    val colors = ui?.colors
    val dark = reseamDark(activity)
    val positiveFill = colors?.primary ?: if (dark) Color.WHITE else Color.BLACK
    val positiveText = colors?.onPrimary ?: if (dark) Color.BLACK else Color.WHITE
    val negativeFill = colors?.surfaceContainerHigh ?: if (dark) Color.rgb(0x23, 0x23, 0x23) else Color.rgb(0xE7, 0xE7, 0xE7)
    val negativeText = colors?.onSurface ?: if (dark) Color.rgb(0xF5, 0xF5, 0xF5) else Color.rgb(0x11, 0x11, 0x11)
    dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.let {
        styleButton(it, positiveFill, positiveText, activity)
    }
    dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.let {
        styleButton(it, negativeFill, negativeText, activity)
    }
}

private fun styleButton(button: Button, fill: Int, textColor: Int, activity: Activity) {
    val density = activity.resources.displayMetrics.density
    val height = (36f * density).toInt()
    val horizontal = (16f * density).toInt()
    val shape =
        GradientDrawable().apply {
            cornerRadius = height / 2f
            setColor(fill)
        }
    button.background =
        RippleDrawable(
            ColorStateList.valueOf(withAlpha(textColor, 0.18f)),
            shape,
            null,
        )
    button.setTextColor(textColor)
    button.setTextSize(14f)
    button.isAllCaps = false
    button.includeFontPadding = false
    button.stateListAnimator = null
    button.minWidth = (72f * density).toInt()
    button.minHeight = height
    button.minimumHeight = height
    button.layoutParams?.height = height
    button.setPadding(horizontal, 0, horizontal, 0)
    button.typeface = customTypeface(button.typeface)
    button.requestLayout()
}

private fun spaceButtonBar(dialog: AlertDialog, activity: Activity) {
    val density = activity.resources.displayMetrics.density
    val top = (12f * density).toInt()
    val bottom = (8f * density).toInt()
    val buttons =
        listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE)
            .mapNotNull(dialog::getButton)
    buttons
        .mapNotNull { it.parent as? ViewGroup }
        .distinct()
        .forEach { bar ->
            bar.setPadding(bar.paddingLeft, top, bar.paddingRight, bottom)
            bar.layoutParams?.height = ViewGroup.LayoutParams.WRAP_CONTENT
            bar.requestLayout()
        }
    val gap = (6f * density).toInt()
    dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.let { button ->
        (button.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.marginEnd = gap
            button.layoutParams = it
        }
    }
}

private fun customTypeface(base: Typeface?): Typeface? =
    runCatching {
        Class.forName("app.naxril.fonts.Fonts")
            .getMethod("typeface", Typeface::class.java)
            .invoke(null, base) as? Typeface
    }.getOrNull() ?: base

private fun withAlpha(color: Int, fraction: Float): Int =
    (color and 0x00FFFFFF) or ((Color.alpha(color) * fraction).toInt().coerceIn(0, 255) shl 24)

/** The light or dark mode of the Reseam screen the picker opens over. */
private fun reseamDark(activity: Activity): Boolean =
    runCatching { ReseamPatches.bundle().ui(activity).theme.dark }
        .getOrElse {
            activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
        }

/** Refuses a non-empty recipient list that names no usable username. */
@Export
fun problemWithRecipients(value: String): String? =
    if (value.isNotBlank() && handlesOf(value).isEmpty()) {
        TikTokStrings.streakValidationRecipients
    } else {
        null
    }

/** Opens Android's notification settings for TikTok. */
@Export
fun openNotificationSettings(activity: Activity) {
    val context = activity.applicationContext
    val intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    try {
        activity.startActivity(intent)
    } catch (_: Throwable) {
        val fallback =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:${context.packageName}"))
        try {
            activity.startActivity(fallback)
        } catch (error: Throwable) {
            Logger.warn(error) { "Streak: notification settings unavailable" }
        }
    }
}

private fun startSend(
    context: Context,
    requireEnabled: Boolean,
    fromNotification: Boolean,
    force: Boolean = false,
    showToast: Boolean = true,
    remindOnFailure: Boolean = false,
    done: (() -> Unit)? = null,
) {
    if (!sending.compareAndSet(false, true)) {
        if (showToast) context.showToast(TikTokStrings.streakToastBusy)
        done?.invoke()
        return
    }
    val worker =
        Thread(
            {
                val result =
                    try {
                        attempt(context, requireEnabled, force)
                    } catch (error: Throwable) {
                        Logger.warn(error) { "Streak: send failed" }
                        SendResult(TikTokStrings.streakToastFailed, allSent = false)
                    }
                Log.e("StreakAuto", "result allSent=${result.allSent} message=${result.message}")
                val posted =
                    postToMainThread {
                        try {
                            if (
                                result.allSent ||
                                    !StreakSettings.streakReminder.value ||
                                    recipients().isEmpty()
                            ) {
                                cancelReminder(context)
                            } else if (fromNotification || remindOnFailure) {
                                showReminder(context, failed = true)
                            }
                            if (showToast) context.showToast(result.message)
                        } finally {
                            sending.set(false)
                            done?.invoke()
                        }
                    }
                if (!posted) {
                    sending.set(false)
                    done?.invoke()
                }
            },
            "naxril-streak-send",
        )
    try {
        worker.start()
    } catch (error: Throwable) {
        sending.set(false)
        done?.invoke()
        Logger.warn(error) { "Streak: send thread unavailable" }
    }
}

private fun attempt(context: Context, requireEnabled: Boolean, force: Boolean): SendResult {
    if (requireEnabled && !StreakSettings.streakReminder.value) {
        return SendResult(TikTokStrings.streakToastFailed, allSent = false)
    }
    val handles = recipients()
    if (handles.isEmpty()) {
        return SendResult(TikTokStrings.streakToastNoRecipients, allSent = false)
    }
    if (stickerMode() && !hasSticker(context)) {
        return SendResult(TikTokStrings.streakStickerMissing, allSent = false)
    }
    val cold = isColdProcess()
    val budget = if (cold) SEND_BUDGET_MILLIS else OPEN_BUDGET_MILLIS
    val deadline = SystemClock.elapsedRealtime() + budget
    val self = awaitSignedIn(deadline)
        ?: return SendResult(TikTokStrings.streakToastSignedOut, allSent = false)
    val owner = boundOwner(context, self)
        ?: return SendResult(TikTokStrings.streakToastOtherAccount, allSent = false)
    if (owner != self) rebind(context, self)

    val pending = if (force) handles else handles.filterNot { wasSent(context, it) }
    if (pending.isEmpty()) {
        return SendResult(TikTokStrings.streakToastAlready, allSent = true)
    }
    if (!prepareMessaging(context, deadline, cold)) {
        return SendResult(TikTokStrings.streakToastNotReady, allSent = false)
    }
    if (cold) {
        val wait = minOf(WARM_UP_MILLIS, deadline - SystemClock.elapsedRealtime() - 8_000L)
        if (wait > 0) SystemClock.sleep(wait)
    }

    var sent = 0
    var failed = 0
    var notFound = false
    for (handle in pending) {
        if (SystemClock.elapsedRealtime() >= deadline - 1_000L) {
            failed++
            continue
        }
        val conversation =
            conversationFor(context, self, handle) ?: run {
                notFound = true
                failed++
                continue
            }
        try {
            val beforeSend = {
                if (requireEnabled && !StreakSettings.streakReminder.value) {
                    throw CancelledDelivery()
                }
                if (!force && wasSent(context, handle)) throw CancelledDelivery()
                if (boundOwner(context) != self) throw CancelledDelivery()
            }
            if (stickerMode()) {
                beforeSend()
                send(context, conversation)
            } else {
                deliver(
                    context,
                    conversation,
                    message(),
                    before = beforeSend,
                    waitMillis = deadline - SystemClock.elapsedRealtime(),
                )
            }
            markSent(context, handle)
            sent++
            settleAfterHandOff()
        } catch (cancelled: CancelledDelivery) {
            if (wasSent(context, handle)) sent++ else failed++
        } catch (unconfirmed: UnconfirmedDelivery) {
            markSent(context, handle)
            sent++
            Logger.warn(unconfirmed) { "Streak: delivery unconfirmed" }
        } catch (error: Throwable) {
            failed++
            Logger.warn(error) { "Streak: chat failed" }
        }
    }

    val all = allSent(context, handles)
    val message =
        when {
            all && sent > 0 -> TikTokStrings.streakToastSent
            all -> TikTokStrings.streakToastAlready
            sent > 0 -> TikTokStrings.streakToastPartial
            notFound -> TikTokStrings.streakToastNotFound
            failed > 0 -> TikTokStrings.streakToastFailed
            else -> TikTokStrings.streakToastNotReady
        }
    return SendResult(message, all)
}

private fun reconcile(context: Context) {
    val enabled = StreakSettings.streakReminder.value
    setReceiverEnabled(context, enabled)
    val alarms = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    alarms.cancel(showPendingIntent(context))
    if (!enabled) {
        cancelReminder(context)
        clearAlarm(context)
        return
    }
    val minute = minuteOfDay(StreakSettings.streakTime.value) ?: DEFAULT_MINUTE
    schedule(context, nextTrigger(System.currentTimeMillis(), minute))
}

private fun schedule(context: Context, at: Long) {
    val alarms = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    val show = showPendingIntent(context)
    try {
        alarms.cancel(show)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        val clock = if (exact) clockPendingIntent(context) else null
        when {
            clock != null ->
                alarms.setAlarmClock(AlarmManager.AlarmClockInfo(at, clock), show)
            exact ->
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, show)
            else ->
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, show)
        }
        rememberAlarm(context, at)
    } catch (error: Throwable) {
        Logger.warn(error) { "Streak: alarm unavailable" }
    }
}

private fun setReceiverEnabled(context: Context, enabled: Boolean) {
    try {
        val packages = context.packageManager
        val receiver = ComponentName(context, StreakReceiver::class.java)
        val wanted =
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        if (packages.getComponentEnabledSetting(receiver) != wanted) {
            packages.setComponentEnabledSetting(receiver, wanted, PackageManager.DONT_KILL_APP)
        }
    } catch (error: Throwable) {
        Logger.info(error) { "Streak: no receiver in the manifest" }
    }
}

internal fun recipients(): List<String> = handlesOf(StreakSettings.streakRecipients.value)

internal fun handlesOf(value: String): List<String> =
    value
        .split(Regex("[,\\r\\n]+"))
        .mapNotNull { handleOf(it) }
        .distinct()

internal fun handleOf(entry: String): String? {
    var text = entry.trim()
    if (text.isEmpty()) return null
    if (text.startsWith("http:", true) || text.startsWith("https:", true)) {
        if ('@' !in text) return null
        text = text.substringAfterLast('@')
    } else if (text.startsWith("@")) {
        text = text.substring(1)
    }
    if (!text.matches(Regex("[A-Za-z0-9._]+"))) return null
    return text.lowercase(Locale.ROOT)
}

private fun message(): String =
    StreakSettings.streakMessage.value.trim().ifEmpty { DEFAULT_MESSAGE }

private fun minuteOfDay(value: String): Int? {
    val parts = value.trim().split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}

private fun formatMinute(minute: Int): String =
    String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60)

/** Milliseconds left to the next armed slot. */
private fun remainingUntilReminder(): Long {
    val minute = minuteOfDay(StreakSettings.streakTime.value) ?: DEFAULT_MINUTE
    val now = System.currentTimeMillis()
    return (nextTrigger(now, minute) - now).coerceAtLeast(0L)
}

private fun durationText(millis: Long): String {
    val seconds = millis / 1000
    return String.format(
        Locale.US,
        "%02d:%02d:%02d",
        seconds / 3600,
        (seconds % 3600) / 60,
        seconds % 60,
    )
}

/** The minute after midnight on the day [now] falls on. */
private fun at(now: Long, minute: Int): Long =
    Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, minute / 60)
        set(Calendar.MINUTE, minute % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

private fun nextTrigger(now: Long, minute: Int): Long {
    val calendar =
        Calendar.getInstance().apply {
            timeInMillis = at(now, minute)
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }
    return calendar.timeInMillis
}
