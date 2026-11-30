// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.core

import app.reseam.patch.settings.settingsHost
import app.reseam.patch.settings.stored
import app.naxril.patches.bundle.naxrilAbout
import app.naxril.patches.bundle.naxrilBrand
import app.naxril.tiktok.settings.FeedFilterSettings

val tiktokSettings =
    settingsHost("tiktok") {
        compatibleWith(TIKTOK)
        brand(naxrilBrand)
        about(naxrilAbout)
        // The range boundary rows are actions; the values stay stored so the filter and export
        // keep reading the same keys as the source's dialog.
        layout(
            stored(
                FeedFilterSettings.minViews,
                FeedFilterSettings.maxViews,
                FeedFilterSettings.minLikes,
                FeedFilterSettings.maxLikes,
            ),
        )
    }
