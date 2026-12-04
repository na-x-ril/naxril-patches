// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.interaction

import app.reseam.patch.Type
import app.reseam.patch.before
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.settings.MiscSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val KEEP_SCREEN_ON = 128

val keepScreen =
    patch(TikTokPatchStrings.keepScreenOn) {
        description(TikTokPatchStrings.keepScreenOnDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Misc,
                TikTokStrings.sectionDisplay,
                MiscSettings.keepScreenOn,
            ),
        )

        execute {
            // The pause side always clears the flag, so a screen that is no longer in front
            // cannot keep the display awake even after the switch is turned off.
            onPause.before {
                thisObject
                    .callVirtual(
                        "android/app/Activity",
                        "getWindow",
                        "()Landroid/view/Window;",
                    )
                    .callVirtual("android/view/Window", "clearFlags", "(I)V", int(KEEP_SCREEN_ON))
            }
            gate(MiscSettings.keepScreenOn) {
                onResume.before {
                    thisObject
                        .callVirtual(
                            "android/app/Activity",
                            "getWindow",
                            "()Landroid/view/Window;",
                        )
                        .callVirtual("android/view/Window", "addFlags", "(I)V", int(KEEP_SCREEN_ON))
                }
            }
        }
    }

private val baseActivity = klass("com.bytedance.ies.foundation.activity.BaseActivity")

private val onResume =
    baseActivity.method("onResume") {
        params()
        returns(Type.Void)
    }

private val onPause =
    baseActivity.method("onPause") {
        params()
        returns(Type.Void)
    }
