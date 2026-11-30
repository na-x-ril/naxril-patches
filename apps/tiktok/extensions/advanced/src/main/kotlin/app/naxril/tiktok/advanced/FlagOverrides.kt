// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("FlagOverrides")

package app.naxril.tiktok.advanced

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import app.naxril.bundle.ReseamPatches
import app.reseam.runtime.Export
import app.reseam.runtime.Reseam
import org.json.JSONObject
import java.util.concurrent.Executors

private const val PREFS = ReseamPatches.FLAGS_PREFS
private const val KEY_OVERRIDES = "overrides"
private const val KEY_SEEN = "seen"
private const val FLUSH_MS = 5_000L

private var context: Context? = null
private var overrides: Map<String, String>? = null
private var seen: LinkedHashMap<String, String>? = null
private var lastFlush = 0L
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
    overrides = null
    seen = null
    lastFlush = 0L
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
    val map = seen()
    val type = value?.javaClass?.simpleName ?: "null"
    map[key] = "$type|${value ?: "null"}"
    val now = SystemClock.elapsedRealtime()
    if (now - lastFlush < FLUSH_MS) return
    lastFlush = now
    writeSeen(map)
}

/** A snapshot for the picker; flushes anything the debounce has not written yet. */
fun seenFlags(): Map<String, String> {
    val map = seen()
    writeSeen(map)
    return LinkedHashMap(map)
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
    key?.let(overrides()::get)?.let(parse) ?: original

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
    val copy = LinkedHashMap(map)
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
