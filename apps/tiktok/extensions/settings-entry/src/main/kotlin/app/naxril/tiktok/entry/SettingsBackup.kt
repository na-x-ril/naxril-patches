// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("SettingsBackup")

package app.naxril.tiktok.entry

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import android.widget.Toast
import app.naxril.bundle.ReseamPatches
import app.reseam.runtime.Export
import app.reseam.runtime.Reseam
import app.reseam.runtime.Settings
import java.io.File
import java.util.function.Consumer
import org.json.JSONObject

private const val KEY_OVERRIDES = "overrides"
private const val FORMAT = 1
private const val FILE_NAME = "naxril-backup.json"
private const val TAG = "ReseamBackup"

/** Writes settings and flag overrides to one JSON file. */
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

    val file =
        JSONObject()
            .put("bundle", ReseamPatches.NAME)
            .put("format", FORMAT)
            .put("settings", settings)
            .put("flags", flagOverrides(activity))

    Reseam.saveFile(activity, FILE_NAME, "application/json", Consumer { uri ->
        Thread {
            val saved =
                runCatching {
                    activity.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                        output.write(file.toString(2).toByteArray(Charsets.UTF_8))
                    } ?: error("No output stream")
                }.isSuccess
            toast(activity, if (saved) "Backup saved" else "Backup failed")
        }.start()
    })
}

/** Reads a backup and applies settings and flag overrides. */
@Export
fun restore(activity: Activity) {
    Log.i(TAG, "Restore requested")
    Reseam.openFile(
        activity,
        listOf("application/json", "text/plain", "application/octet-stream"),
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
                        archive.optJSONObject("settings")?.let { values ->
                            Class.forName("app.reseam.runtime.SettingsExportKt")
                                .getMethod("import", Settings::class.java, JSONObject::class.java)
                                .invoke(null, ReseamPatches.bundle().settings, values) as? Int
                        } ?: 0
                    }.getOrDefault(0)

                archive.optJSONObject("flags")?.let { values ->
                    flags(activity)
                        .edit()
                        .putString(KEY_OVERRIDES, values.toString())
                        .commit()
                    reload("app.naxril.tiktok.advanced.FlagOverrides")
                }
                reload("app.naxril.fonts.Fonts")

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
    fontFile(activity).delete()
    reload("app.naxril.tiktok.advanced.FlagOverrides")
    reload("app.naxril.fonts.Fonts")
    ReseamPatches.bundle().refreshRows()
}

private fun read(activity: Activity, uri: Uri): JSONObject? =
    runCatching {
        activity.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
            JSONObject(it.readText())
        }
    }
        .getOrNull()

private fun flags(activity: Activity): SharedPreferences =
    activity.getSharedPreferences(ReseamPatches.FLAGS_PREFS, Context.MODE_PRIVATE)

private fun flagOverrides(activity: Activity): JSONObject =
    runCatching { JSONObject(flags(activity).getString(KEY_OVERRIDES, "")) }
        .getOrDefault(JSONObject())

private fun fontFile(activity: Activity): File = File(activity.filesDir, "reseam/font")

private fun reload(className: String) {
    runCatching { Class.forName(className).getMethod("reload").invoke(null) }
}

private fun toast(activity: Activity, message: String) {
    activity.runOnUiThread {
        if (!activity.isFinishing) Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }
}
