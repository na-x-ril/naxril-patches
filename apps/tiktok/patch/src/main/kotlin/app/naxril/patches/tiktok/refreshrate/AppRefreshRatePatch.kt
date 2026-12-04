// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.refreshrate

import app.reseam.patch.Type
import app.reseam.patch.before
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.refreshrate.bindings.RefreshRate
import app.naxril.tiktok.settings.MiscSettings
import app.naxril.tiktok.settings.TikTokStrings

val appRefreshRate =
    patch(TikTokPatchStrings.appRefreshRate) {
        description(TikTokPatchStrings.appRefreshRateDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Misc,
                TikTokStrings.sectionRefreshRate,
                MiscSettings.refreshRate,
            ),
        )

        execute {
            onResume.before { call(RefreshRate.applyRate, thisObject) }
        }
    }

private val baseActivity = klass("com.bytedance.ies.foundation.activity.BaseActivity")

private val onResume =
    baseActivity.method("onResume") {
        params()
        returns(Type.Void)
    }
