// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("FlagOverrides")

package app.naxril.tiktok.advanced

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import app.naxril.bundle.ReseamPatches
import app.naxril.tiktok.settings.TweaksSettings
import app.reseam.runtime.Export
import app.reseam.runtime.Reseam
import org.json.JSONObject
import java.util.concurrent.Executors

private const val PREFS = ReseamPatches.FLAGS_PREFS
private const val KEY_OVERRIDES = "overrides"
private const val KEY_SEEN = "seen"
private const val FLUSH_MS = 5_000L

/**
 * The flags this bundle forces on, keyed by flag and read once per process from the Forced flags
 * settings. A forced value beats a user override, so a flag the user also set by hand keeps the
 * value the switch promises. Each flag applies only while its switch is on.
 */
private const val AVATAR_LEFT = "profile_left_align_avatar_at_right_opt"
private const val SEAMLESS_SEARCH = "search_detail_seamless_transition_v1"
private const val COMMENT_THRESHOLD = "comment_auto_load_more_threshold"
private const val PLAYBACK_3X = "feed_support_3x_speed"
private const val SPEED_LOCK = "long_press_speed_up_lock"
private const val SPEED_ENABLE = "long_press_speed_up_enable"
private const val TAKO_MENTION = "enable_tako_quick_mention"
private const val FOLLOW_TAP_AREA = "home_ui_optimize_follow_clickable_area"
private const val DETAIL_TRANSITION = "detail_saf_transition_anim"

private var context: Context? = null
private var overrides: Map<String, String>? = null
private var forced: Map<String, String>? = null
private var seen: LinkedHashMap<String, String>? = null
private var lastFlush = 0L
private val seenLock = Any()
private val writer = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "naxril-flags").apply { isDaemon = true }
}

@Export
fun open(activity: Activity) {
    openFlagsScreen(activity)
}

/** Drops the cached values after a backup restore wrote the preferences directly. */
@Export
fun reload() {
    synchronized(seenLock) {
        overrides = null
        forced = null
        seen = null
        lastFlush = 0L
    }
}

@Export
fun booleanOverride(key: String?, original: Boolean): Boolean =
    override(key, original) { it.toBooleanStrictOrNull() }

@Export
fun intOverride(key: String?, original: Int): Int = override(key, original) { it.toIntOrNull() }

@Export
fun longOverride(key: String?, original: Long): Long = override(key, original) { it.toLongOrNull() }

@Export
fun stringOverride(key: String?, original: String?): String? = override(key, original) { it }

@Export fun recordBoolean(key: String?, value: Boolean) = record(key, value)

@Export fun recordInt(key: String?, value: Int) = record(key, value)

@Export fun recordLong(key: String?, value: Long) = record(key, value)

@Export fun recordString(key: String?, value: String?) = record(key, value)

private fun record(key: String?, value: Any?) {
    if (key.isNullOrBlank() || !Reseam.isStarted) return
    synchronized(seenLock) {
        val map = seen()
        val type = value?.javaClass?.simpleName ?: "null"
        map[key] = "$type|${value ?: "null"}"
        val now = SystemClock.elapsedRealtime()
        if (now - lastFlush >= FLUSH_MS) {
            lastFlush = now
            writeSeen(map)
        }
    }
}

/** A snapshot for the picker; flushes anything the debounce has not written yet. */
fun seenFlags(): Map<String, String> =
    synchronized(seenLock) {
        val map = seen()
        writeSeen(map)
        LinkedHashMap(map)
    }

fun overridden(): Map<String, String> = LinkedHashMap(overrides())

fun setOverride(key: String, value: String) {
    if (key.isBlank()) return
    val map = LinkedHashMap(overrides())
    map[key] = value
    overrides = map
    writeOverrides(map)
}

fun removeOverride(key: String) {
    val map = LinkedHashMap(overrides())
    if (map.remove(key) == null) return
    overrides = map
    writeOverrides(map)
}

fun clearOverrides() {
    if (overrides().isEmpty()) return
    overrides = emptyMap()
    writeOverrides(emptyMap())
}

private inline fun <T> override(key: String?, original: T, parse: (String) -> T?): T =
    key?.let { forced()[it] ?: overrides()[it] }?.let(parse) ?: original

/**
 * The forced flags for this process, built once from the settings. A read before the settings are
 * ready returns nothing, so an early flag keeps the app's own value and the first later read gets
 * the forced one.
 */
private fun forced(): Map<String, String> {
    forced?.let { return it }
    if (!Reseam.isStarted) return emptyMap()
    val built =
        try {
            buildMap {
                if (TweaksSettings.profileAvatarLeft.value) put(AVATAR_LEFT, "false")
                if (TweaksSettings.seamlessSearch.value) put(SEAMLESS_SEARCH, "1")
                if (TweaksSettings.autoLoadComments.value) {
                    put(COMMENT_THRESHOLD, threshold().toString())
                }
                if (TweaksSettings.threeTimesSpeed.value) put(PLAYBACK_3X, "true")
                if (TweaksSettings.lockLongPressSpeed.value) put(SPEED_LOCK, "1")
                if (TweaksSettings.longPressSpeedUp.value) put(SPEED_ENABLE, "true")
                if (TweaksSettings.takoQuickMention.value) put(TAKO_MENTION, "1")
                if (TweaksSettings.followButtonInset.value) put(FOLLOW_TAP_AREA, "true")
                if (TweaksSettings.minimalDetailAnimation.value) put(DETAIL_TRANSITION, "1")
            }
        } catch (_: Throwable) {
            // A damaged preferences file must not take every flag read down with it.
            emptyMap()
        }
    forced = built
    return built
}

private fun threshold(): Int =
    TweaksSettings.commentLoadThreshold.value
        .trim()
        .toIntOrNull()
        ?.coerceIn(1, 10_000)
        ?: 20

/** Validation for the numeric text setting; a bad entry keeps the old value. */
@Export
fun validThreshold(value: String?): Boolean =
    value?.trim()?.toIntOrNull()?.let { it in 1..10_000 } ?: false

private fun overrides(): Map<String, String> {
    overrides?.let { return it }
    if (!Reseam.isStarted) return emptyMap()
    val loaded = read(KEY_OVERRIDES).let { raw ->
        runCatching {
            val json = JSONObject(raw)
            buildMap { json.keys().forEach { key -> put(key, json.optString(key)) } }
        }.getOrDefault(emptyMap())
    }
    overrides = loaded
    return loaded
}

private fun seen(): LinkedHashMap<String, String> {
    seen?.let { return it }
    if (!Reseam.isStarted) return LinkedHashMap()
    val loaded = read(KEY_SEEN).let { raw ->
        runCatching {
            val json = JSONObject(raw)
            LinkedHashMap<String, String>().apply { json.keys().forEach { key -> put(key, json.optString(key)) } }
        }.getOrDefault(LinkedHashMap())
    }
    seen = loaded
    return loaded
}

private fun read(key: String): String = prefs()?.getString(key, "").orEmpty()

private fun writeSeen(map: Map<String, String>) {
    // Copy on the caller's thread; build the JSON and write on the writer. A feed bind can read
    // thousands of flags, and serialising that map on the main thread is a visible frame drop.
    // The copy is locked because record() calls from boot tasks run on several threads.
    val copy = synchronized(seenLock) { LinkedHashMap(map) }
    writer.execute {
        val json = JSONObject().apply { copy.forEach { (key, value) -> put(key, value) } }.toString()
        prefs()?.edit()?.putString(KEY_SEEN, json)?.apply()
    }
}

private fun writeOverrides(map: Map<String, String>) {
    val json = JSONObject().apply { map.forEach { (key, value) -> put(key, value) } }.toString()
    prefs()?.edit()?.putString(KEY_OVERRIDES, json)?.apply()
}

private fun prefs() = context()?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

private fun context(): Context? {
    context?.let { return it }
    val found =
        try {
            Class.forName("android.app.ActivityThread")
                .getMethod("currentApplication")
                .invoke(null) as? Context
        } catch (_: Throwable) {
            null
        }
    context = found
    return found
}
