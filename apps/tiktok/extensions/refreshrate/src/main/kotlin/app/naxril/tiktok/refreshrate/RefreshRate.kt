// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("RefreshRate")

package app.naxril.tiktok.refreshrate

import android.app.Activity
import android.view.Window
import android.view.WindowManager
import app.reseam.runtime.Export
import app.naxril.tiktok.settings.MiscSettings

private fun requestedFps(): Int = MiscSettings.refreshRate.value.toIntOrNull() ?: 0

/** Applies the chosen rate to the activity that just came forward. */
@Export
fun applyRate(activity: Activity?) {
    if (activity == null || activity.isFinishing) return
    val fps = requestedFps()
    if (fps <= 0) return
    val window = activity.window ?: return
    val attributes = window.attributes
    if (attributes.preferredRefreshRate != fps.toFloat()) {
        attributes.preferredRefreshRate = fps.toFloat()
        window.attributes = attributes
    }
}

/** TikTok's refresh rate change, with the chosen rate winning over "keep" while it is set. */
@Export
fun setAttributes(window: Window, attributes: WindowManager.LayoutParams) {
    val fps = requestedFps()
    if (fps > 0) {
        attributes.preferredRefreshRate = fps.toFloat()
    } else if (MiscSettings.keepRefreshRate.value) {
        attributes.preferredRefreshRate = 0f
    }
    window.attributes = attributes
}
