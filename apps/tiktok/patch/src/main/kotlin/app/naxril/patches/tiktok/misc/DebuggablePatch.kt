// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.misc

import app.reseam.patch.patch
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES

// android:debuggable is baked in at install time, so ADB run-as can only reach a build patched
// with this on. Keep it opt-in and off daily-driver builds: any app on the device can then read
// TikTok's private files through run-as while the debuggable build is installed.
val debuggableApp =
    patch(TikTokPatchStrings.debuggable) {
        description(TikTokPatchStrings.debuggableDescription)
        compatibleWith(*TIKTOK_PACKAGES)

        execute {
            manifest.edit {
                val application =
                    findByTag("application").singleOrNull()
                        ?: error("Debuggable app: the manifest has no application")
                application["android:debuggable"] = "true"
            }
        }
    }
