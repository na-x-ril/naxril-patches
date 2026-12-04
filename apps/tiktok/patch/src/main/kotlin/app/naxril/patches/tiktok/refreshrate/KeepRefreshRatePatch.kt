// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.refreshrate

import app.reseam.patch.dex.AccessFlags
import app.reseam.patch.dex.fieldRef
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.point
import app.reseam.patch.redirectTo
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.refreshrate.bindings.RefreshRate
import app.naxril.tiktok.settings.MiscSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val PREFERRED_REFRESH_RATE = "preferredRefreshRate"

val keepRefreshRate =
    patch(TikTokPatchStrings.keepRefreshRate) {
        description(TikTokPatchStrings.keepRefreshRateDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Misc,
                TikTokStrings.sectionRefreshRate,
                MiscSettings.keepRefreshRate,
            ),
        )

        execute {
            listOf(playerRefreshRate, startupRefreshRate).forEach {
                it.point {
                        invokeVirtual {
                            owner("android.view.Window")
                            name("setAttributes")
                        }
                    }
                    .redirectTo(RefreshRate.setAttributes)
            }
        }
    }

private val playerRefreshRate =
    method("playerRefreshRate") {
        inClass(klass("com.ss.android.ugc.aweme.feed.controller.PlayerController"))
        flags(AccessFlags.STATIC)
        custom { instructions.any { it.fieldRef?.name == PREFERRED_REFRESH_RATE } }
    }

private val startupRefreshRate =
    method("startupRefreshRate") { strings("setRefreshRateIfNeeded preferredRefreshRate:") }
