// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("SettingsBackup")

package app.naxril.tiktok.entry

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import android.util.Log
import android.widget.Toast
import app.naxril.bundle.ReseamPatches
import app.reseam.runtime.Export
import app.reseam.runtime.Reseam
import app.reseam.runtime.Settings
import java.io.ByteArrayInputStream
import java.util.function.Consumer
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONObject

private const val KEY_OVERRIDES = "overrides"
private const val FORMAT = 2
private const val FILE_NAME = "naxril-backup.zip"
private const val TAG = "ReseamBackup"
private const val FONT_CLASS = "app.naxril.fonts.Fonts"
private const val JSON_ENTRY = "backup.json"
private const val FONT_ENTRY = "font"

private data class Archive(val json: JSONObject, val font: ByteArray?)

/** Writes settings, flag overrides and the custom font bytes to one ZIP file. */
@Export
fun backup(activity: Activity) {
    Log.i(TAG, "Backup requested")
    val bundle = ReseamPatches.bundle()
    val settings =
        runCatching {
            Class.forName("app.reseam.runtime.SettingsExportKt")
                .getMethod("export", Settings::class.java)
                .invoke(null, bundle.settings) as? JSONObject
        }
            .getOrNull()
    if (settings == null) {
        toast(activity, "Backup failed")
        return
    }

    val json =
        JSONObject()
            .put("bundle", ReseamPatches.NAME)
            .put("format", FORMAT)
            .put("settings", settings)
            .put("flags", prunedFlags(activity))
    val font = fontBackup()

    Reseam.saveFile(activity, FILE_NAME, "application/zip", Consumer { uri ->
        Thread {
            val saved =
                runCatching {
                    activity.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                        ZipOutputStream(output).use { zip ->
                            zip.putNextEntry(ZipEntry(JSON_ENTRY))
                            zip.write(json.toString(2).toByteArray(Charsets.UTF_8))
                            zip.closeEntry()
                            if (!font.isNullOrEmpty()) {
                                zip.putNextEntry(ZipEntry(FONT_ENTRY))
                                zip.write(Base64.decode(font, Base64.NO_WRAP))
                                zip.closeEntry()
                            }
                        }
                    } ?: error("No output stream")
                }.isSuccess
            toast(activity, if (saved) "Backup saved" else "Backup failed")
        }.start()
    })
}

/** Reads a backup and applies settings, flag overrides and the custom font. */
@Export
fun restore(activity: Activity) {
    Log.i(TAG, "Restore requested")
    Reseam.openFile(
        activity,
        listOf("application/zip", "application/json", "text/plain", "application/octet-stream"),
        Consumer { uri ->
            Log.i(TAG, "Restore picked $uri")
            Thread {
                val archive = read(activity, uri)
                if (archive == null) {
                    toast(activity, "Restore failed")
                    return@Thread
                }

                val applied =
                    runCatching {
                        archive.json.optJSONObject("settings")?.let { values ->
                            Class.forName("app.reseam.runtime.SettingsExportKt")
                                .getMethod("import", Settings::class.java, JSONObject::class.java)
                                .invoke(null, ReseamPatches.bundle().settings, values) as? Int
                        } ?: 0
                    }.getOrDefault(0)

                archive.json.optJSONObject("flags")?.let { values ->
                    flags(activity)
                        .edit()
                        .putString(KEY_OVERRIDES, pruned(values).toString())
                        .commit()
                    reload("app.naxril.tiktok.advanced.FlagOverrides")
                }
                // Null clears the old cached font, so a backup with no font cannot leave one behind.
                restoreFont(archive.font?.let { Base64.encodeToString(it, Base64.NO_WRAP) })
                reload(FONT_CLASS)

                activity.runOnUiThread {
                    ReseamPatches.bundle().refreshRows()
                    toast(activity, "Restored $applied settings")
                }
            }.start()
        },
    )
}

/**
 * Asks before clearing the bundle's settings store. The values fall back to their declared defaults
 * on the next read, and the open settings screen is refreshed.
 */
@Export
fun resetSettings(activity: Activity) {
    val ui = runCatching { ReseamPatches.bundle().ui(activity) }.getOrNull()
    if (ui == null) {
        resetNow(activity)
        return
    }
    ui.dialog()
        .title("Reset to defaults")
        .message("Every switch in this bundle goes back to its default. This cannot be undone.")
        .dismissAction("Cancel")
        .action("Reset") { resetNow(activity) }
        .show()
}

private fun resetNow(activity: Activity) {
    // The engine's own store, found through the live Settings object: the bundle name can change,
    // and the engine may rename the file, but the object that reads it never moves.
    runCatching {
        val settings = ReseamPatches.bundle().settings
        val field = settings.javaClass.getDeclaredField("prefs").apply { isAccessible = true }
        (field.get(settings) as? SharedPreferences)?.edit()?.clear()?.commit()
    }
    flags(activity).edit().clear().commit()
    restoreFont(null)
    reload("app.naxril.tiktok.advanced.FlagOverrides")
    reload(FONT_CLASS)
    ReseamPatches.bundle().refreshRows()
}

/** ZIP for current backups, plain JSON for the older format that carried a font path. */
private fun read(activity: Activity, uri: Uri): Archive? =
    runCatching {
        val bytes = activity.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            readZip(bytes)
        } else {
            Archive(JSONObject(String(bytes, Charsets.UTF_8)), null)
        }
    }.getOrNull()

private fun readZip(bytes: ByteArray): Archive? {
    var json: JSONObject? = null
    var font: ByteArray? = null
    runCatching {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when (entry.name) {
                    JSON_ENTRY -> json = JSONObject(String(zip.readBytes(), Charsets.UTF_8))
                    FONT_ENTRY -> font = zip.readBytes()
                }
                zip.closeEntry()
            }
        }
    }
    return json?.let { Archive(it, font) }
}

private fun flags(activity: Activity): SharedPreferences =
    activity.getSharedPreferences(ReseamPatches.FLAGS_PREFS, Context.MODE_PRIVATE)

private fun flagOverrides(activity: Activity): JSONObject =
    runCatching { JSONObject(flags(activity).getString(KEY_OVERRIDES, "")) }
        .getOrDefault(JSONObject())

/**
 * Drops flag overrides the current TikTok build never reads. A flag that has not been seen since
 * this install cannot apply, and carrying it through a backup only keeps dead keys alive. When no
 * flag has been seen yet the store is left whole, since nothing proves the keys are dead.
 */
private fun prunedFlags(activity: Activity): JSONObject {
    val stored = flagOverrides(activity)
    val seen =
        runCatching {
            Class.forName("app.naxril.tiktok.advanced.FlagOverrides")
                .getMethod("seenFlags")
                .invoke(null) as? Map<*, *>
        }.getOrNull()
    if (seen.isNullOrEmpty() || stored.length() == 0) return stored
    val kept = JSONObject()
    val keys = stored.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        if (seen.containsKey(key)) kept.put(key, stored.opt(key))
    }
    if (kept.length() != stored.length()) {
        flags(activity).edit().putString(KEY_OVERRIDES, kept.toString()).commit()
        reload("app.naxril.tiktok.advanced.FlagOverrides")
    }
    return kept
}

private fun pruned(values: JSONObject): JSONObject {
    val seen =
        runCatching {
            Class.forName("app.naxril.tiktok.advanced.FlagOverrides")
                .getMethod("seenFlags")
                .invoke(null) as? Map<*, *>
        }.getOrNull()
    if (seen.isNullOrEmpty()) return values
    val kept = JSONObject()
    val keys = values.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        if (seen.containsKey(key)) kept.put(key, values.opt(key))
    }
    return kept
}

private fun fontBackup(): String? =
    runCatching { Class.forName(FONT_CLASS).getMethod("fontBackup").invoke(null) as? String }.getOrNull()

private fun restoreFont(base64: String?) {
    runCatching {
        Class.forName(FONT_CLASS).getMethod("restoreFont", String::class.java).invoke(null, base64)
    }
}

private fun reload(className: String) {
    runCatching { Class.forName(className).getMethod("reload").invoke(null) }
}

private fun toast(activity: Activity, message: String) {
    activity.runOnUiThread {
        if (!activity.isFinishing) Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }
}
