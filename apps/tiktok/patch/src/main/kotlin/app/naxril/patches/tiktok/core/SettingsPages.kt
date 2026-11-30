// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.core

import app.reseam.patch.settings.SettingsPage
import app.reseam.patch.settings.Vector
import app.naxril.tiktok.settings.TikTokStrings

/**
 * The settings pages, mirroring the onlynazril categories: Feed, Content & appearance, Privacy,
 * Download and Misc. About is the host's own `about` page.
 */
internal object TikTokSettingsPages {
    val Feed =
        SettingsPage(
            "feed",
            TikTokStrings.pageFeed,
            order = 0,
            summary = TikTokStrings.pageFeedSummary,
            icon = Vector.lucide("layout-list"),
        )
    val ContentAndAppearance =
        SettingsPage(
            "content",
            TikTokStrings.pageContent,
            order = 10,
            summary = TikTokStrings.pageContentSummary,
            icon = Vector.lucide("palette"),
        )
    val Privacy =
        SettingsPage(
            "privacy",
            TikTokStrings.pagePrivacy,
            order = 20,
            summary = TikTokStrings.pagePrivacySummary,
            icon = Vector.lucide("shield"),
        )
    val Download =
        SettingsPage(
            "download",
            TikTokStrings.pageDownload,
            order = 30,
            summary = TikTokStrings.pageDownloadSummary,
            icon = Vector.lucide("download"),
        )
    val Misc =
        SettingsPage(
            "misc",
            TikTokStrings.pageMisc,
            order = 40,
            summary = TikTokStrings.pageMiscSummary,
            icon = Vector.lucide("sliders-horizontal"),
        )
}
