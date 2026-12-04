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
import app.naxril.patches.tiktok.core.VIDEO_ITEM_PARAMS
import app.naxril.patches.tiktok.core.tiktokSettings
import app.naxril.tiktok.settings.FeedSettings
import app.naxril.tiktok.settings.TikTokStrings

val pauseImageSearch =
    patch(TikTokPatchStrings.pauseImageSearch) {
        description(TikTokPatchStrings.pauseImageSearchDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        settings(
            tiktokSettings,
            section(
                TikTokSettingsPages.Feed,
                TikTokStrings.sectionPause,
                FeedSettings.pauseImageSearch,
            ),
        )

        execute {
            gate(FeedSettings.pauseImageSearch) {
                pauseItems.before {
                    returnValue(newInstance("Ljava/util/ArrayList;", "()V"))
                }
                visualTag.alwaysReturn(false)
            }
        }
    }

// The pause-panel item manager is the class that builds the row from the photo-search service.
private val pauseManager = klass("pauseManager") { strings("PausePanelItemManager") }

private val pauseItems =
    method("pauseItems") {
        inClass(pauseManager)
        paramCount(1)
        returns(Type.List)
        custom { parameterTypes[0].startsWith("L") }
    }

private val visualTag =
    method("visualTag") {
        params(VIDEO_ITEM_PARAMS)
        returns(Type.Boolean)
        custom {
            owner ==
                "Lcom/ss/android/ugc/aweme/search/entry/visualsearch/ui/SearchVisualTagComponentTrigger;"
        }
    }
