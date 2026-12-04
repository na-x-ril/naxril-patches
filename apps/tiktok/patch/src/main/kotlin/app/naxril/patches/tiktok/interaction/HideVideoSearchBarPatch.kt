// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.interaction

import app.reseam.patch.Type
import app.reseam.patch.klass
import app.reseam.patch.method
import app.reseam.patch.patch
import app.reseam.patch.settings.gate
import app.reseam.patch.settings.section
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES
import app.naxril.patches.tiktok.core.TikTokSettingsPages
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.settings.FeedSettings
import app.naxril.tiktok.settings.TikTokStrings

private const val BOTTOM_BAR = "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar"

// Each bar's trigger decides per video whether the bar shows.
private val TRIGGERS =
    listOf(
        "FeedSearchBottomBarAssemTrigger",
        "FeedSearchBottomBarAssemTriggerV2",
        "FeedEcSearchBottomBarAssemTrigger",
        "AdFeedSearchBottomBarAssemTrigger",
    )

val hideVideoSearchBar =
    patch(TikTokPatchStrings.hideVideoSearchBar) {
        description(TikTokPatchStrings.hideVideoSearchBarDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Feed,
                TikTokStrings.sectionSearch,
                FeedSettings.hideVideoSearchBar,
            ),
        )

        execute {
            gate(FeedSettings.hideVideoSearchBar) {
                TRIGGERS.forEach { showsFor(it).alwaysReturn(false) }
            }
        }
    }

private fun showsFor(trigger: String) =
    method("searchBarShowsFor$trigger") {
        inClass(klass("$BOTTOM_BAR.$trigger"))
        param(0, "com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        paramCount(1)
        returns(Type.Boolean)
    }
