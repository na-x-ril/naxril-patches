// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.fonts

import android.app.Activity
import android.app.Fragment
import android.content.Intent
import android.net.Uri
import app.naxril.fonts.settings.FontSettings

/** Receives the font file the user picks; a framework fragment gets the result without the activity forwarding it. */
@Suppress("DEPRECATION")
class FontRequest : Fragment() {
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        fragmentManager.beginTransaction().remove(this).commit()
        val activity = activity ?: return
        val uri = data?.data
        if (requestCode != REQUEST_CODE || resultCode != Activity.RESULT_OK || uri == null) return
        runCatching {
            activity.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        FontSettings.fontFile.value = uri.toString()
        FontSettings.font.value = "custom"
        reload()
    }

    internal companion object {
        private const val TAG = "ReseamFontRequest"
        private const val REQUEST_CODE = 0x57C5

        fun start(activity: Activity) {
            val request = FontRequest()
            activity.fragmentManager.beginTransaction().add(request, TAG).commitNow()
            val intent =
                Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
                    )
                    .setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, FONT_TYPES)
            request.startActivityForResult(intent, REQUEST_CODE)
        }
    }
}

// Pickers report font files under several types, and some only as generic binary data.
private val FONT_TYPES =
    arrayOf(
        "font/*",
        "application/x-font-ttf",
        "application/x-font-otf",
        "application/font-sfnt",
        "application/octet-stream",
    )
