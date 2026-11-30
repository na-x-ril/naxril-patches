// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("SettingsBackup")

package app.naxril.tiktok.entry

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import app.naxril.bundle.ReseamPatches
import app.reseam.runtime.Export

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
    activity.getSharedPreferences(ReseamPatches.FLAGS_PREFS, Context.MODE_PRIVATE)
        .edit()
        .clear()
        .commit()
    ReseamPatches.bundle().refreshRows()
}
