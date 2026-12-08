// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("StreakState")

package app.naxril.tiktok.streak

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val PREFS = "naxril_streak"
private const val KEY_OWNER = "owner"
private const val KEY_SENT_DAY = "sent_day"
private const val KEY_SENT_HANDLES = "sent_handles"
private const val KEY_NOTIFIED_DAY = "notified_day"
private const val KEY_AUTO_DAY = "auto_day"
private const val KEY_ALARM_AT = "alarm_at"

/** The account the chats belong to. A different account is refused rather than guessed at. */
@Synchronized
internal fun boundOwner(context: Context, uid: String): String? {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val existing = prefs.getString(KEY_OWNER, null)
    if (existing == null || existing.isEmpty()) {
        prefs.edit().putString(KEY_OWNER, uid).commit()
        return uid
    }
    return existing
}

@Synchronized
internal fun boundOwner(context: Context): String? =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_OWNER, null)

/** Whether [handle] was reserved for today already. */
@Synchronized
internal fun wasSent(context: Context, handle: String): Boolean {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    if (prefs.getString(KEY_SENT_DAY, "") != today()) return false
    return prefs.getStringSet(KEY_SENT_HANDLES, emptySet()).orEmpty().contains(key(handle))
}

@Synchronized
internal fun allSent(context: Context, handles: List<String>): Boolean =
    handles.isNotEmpty() && handles.all { wasSent(context, it) }

/** Keeps a successful hand-off from being sent a second time today. */
@Synchronized
internal fun markSent(context: Context, handle: String) {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val day = today()
    val sent =
        if (prefs.getString(KEY_SENT_DAY, "") == day) {
            HashSet(prefs.getStringSet(KEY_SENT_HANDLES, emptySet()).orEmpty())
        } else {
            HashSet()
        }
    sent.add(key(handle))
    prefs.edit().putString(KEY_SENT_DAY, day).putStringSet(KEY_SENT_HANDLES, sent).commit()
}

@Synchronized
internal fun rebind(context: Context, uid: String) {
    context
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .clear()
        .putString(KEY_OWNER, uid)
        .commit()
}

@Synchronized
internal fun clearSent(context: Context) {
    context
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_SENT_DAY)
        .remove(KEY_SENT_HANDLES)
        .remove(KEY_NOTIFIED_DAY)
        .remove(KEY_AUTO_DAY)
        .commit()
}

@Synchronized
internal fun notifiedToday(context: Context): Boolean =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NOTIFIED_DAY, "") == today()

@Synchronized
internal fun markNotified(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_NOTIFIED_DAY, today())
        .commit()
}

/** Guards the closed-app auto mode to one attempt per day. */
@Synchronized
internal fun autoAttemptedToday(context: Context): Boolean =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_AUTO_DAY, "") == today()

@Synchronized
internal fun markAutoAttempted(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_AUTO_DAY, today())
        .commit()
}

@Synchronized
internal fun clearAutoAttempt(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_AUTO_DAY)
        .commit()
}

/** The slot the last schedule() armed. Catch-up uses this, not a time recomputed from the clock. */
@Synchronized
internal fun rememberAlarm(context: Context, at: Long) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .putLong(KEY_ALARM_AT, at)
        .commit()
}

@Synchronized
internal fun clearAlarm(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_ALARM_AT)
        .commit()
}

/** The armed slot when it has passed but is still within the catch-up window. */
@Synchronized
internal fun missedAlarm(context: Context, windowMillis: Long): Long? {
    val at = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_ALARM_AT, 0L)
    val now = System.currentTimeMillis()
    return at.takeIf { it != 0L && now >= it && now - it <= windowMillis }
}

internal fun today(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun key(handle: String): String = handle.lowercase(Locale.ROOT)
